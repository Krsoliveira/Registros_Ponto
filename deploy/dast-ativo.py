#!/usr/bin/env python3
"""DAST ativo: ataca a aplicação de verdade, só em ambiente descartável criado aqui mesmo.

Uso: python3 deploy/dast-ativo.py <imagem-da-app>   (precisa de Docker)
     python3 deploy/dast-ativo.py --so-contrato     (confere só se o contrato cobre as rotas do código)

Sobe PostgreSQL e a aplicação, cria usuários fictícios pela própria API, gera o contrato OpenAPI das
rotas e roda o ZAP api scan como administrador, como funcionário e como auditor. Reprova com alerta alto
sem exceção (.zap/excecoes.txt) ou com cobertura baixa. O repositório é público: o log mostra só
contagens; para ver o detalhe, rode na sua máquina com DAST_DETALHE=1. Nunca aponte para staging
ou produção.
"""

import base64
import json
import os
import re
import secrets
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
from collections import Counter
from datetime import date, timedelta
from pathlib import Path

ZAP_IMAGEM = "zaproxy/zap-stable@sha256:d0fa70b1d435b883ed66ab97f8b50a5406dc75e9fbaeef80a8884293c8f9437c"
RAIZ = Path(__file__).resolve().parent.parent
CONTROLADORES = RAIZ / "src/main/java/com/app/registro_ponto/controlador"
EXCECOES = RAIZ / ".zap/excecoes.txt"
RISCO_QUE_REPROVA = 3  # 0 informativo, 1 baixo, 2 médio, 3 alto
# Fração mínima das rotas do contrato que precisa ter respondido 2xx a algum dos perfis.
COBERTURA_MINIMA = 0.70  # medido em 29/12/2026: 94%
MINUTOS_POR_PERFIL = 20
SUFIXO = str(os.getpid())
REDE, PG, APP = f"ativo-rede-{SUFIXO}", f"ativo-pg-{SUFIXO}", f"ativo-app-{SUFIXO}"

# Rotas que o ataque não toca, sempre com o motivo.
FORA_DA_VARREDURA = {
    ("POST", "/api/auth/sair"): "encerraria a sessão que o próprio ZAP usa",
}


def rotas(ids):
    """(método, caminho, parâmetros de consulta, corpo). Os valores são exemplos válidos e fictícios."""
    hoje = date.today()
    mes, ontem = hoje.strftime("%Y-%m"), str(hoje - timedelta(days=1))
    futuro, fim = str(hoje + timedelta(days=40)), str(hoje + timedelta(days=45))
    mat, est, cargo, esc = ids["matricula"], ids["estabelecimento"], ids["cargo"], ids["escala"]
    pagina = {"pagina": 0, "tamanho": 20}
    periodo = {"matricula": mat, "inicio": ontem, "fim": str(hoje)}
    estab = {"nome": "Filial DAST", "documento": cnpj("220000000001"), "endereco": "Rua Um, 1",
             "fuso": "America/Sao_Paulo"}
    escala = {"estabelecimentoId": est, "nome": "Escala DAST", "entrada": "08:00",
              "saidaIntervalo": "12:00", "retornoIntervalo": "13:00", "saidaFinal": "17:00"}
    pessoa = {"matricula": "DAST900", "nome": "Pessoa Ficticia", "cargaHorariaSemanal": 44,
              "cargoId": ids["cargo_ativo"], "cpf": cpf("900000001"), "estabelecimentoId": est}
    # Entrada e saída juntas: sozinha, a entrada deixaria o dia incompleto e seria recusada.
    marcacoes = [{"tipoMarcacao": "ENTRADA", "dataHora": f"{ontem}T08:00:00"},
                 {"tipoMarcacao": "SAIDA_FINAL", "dataHora": f"{ontem}T17:00:00"}]
    justificativa = "Esqueci de registrar o ponto"
    return [
        ("POST", "/api/auth/login", {}, {"login": "ninguem", "senha": "errada-de-proposito"}),
        ("POST", "/api/auth/esqueci-senha", {}, {"login": "ninguem"}),
        ("POST", "/api/auth/trocar-senha", {}, {"senhaAtual": "errada-de-proposito", "novaSenha": "Outra-senha-1234"}),
        ("GET", "/api/auditoria/funcionarios", {"busca": "Ficticia", **pagina}, None),
        ("GET", "/api/auditoria/inclusoes", {**periodo, **pagina}, None),
        ("GET", "/api/auditoria/marcacoes", {**periodo, **pagina}, None),
        ("GET", "/api/banco-horas", {}, None),
        ("POST", "/api/banco-horas/compensacao", {}, {"motivo": "Folga", "horasCompensadas": 1, "tipo": "SAIR_CEDO",
                                                       "dataCompensacao": str(hoje)}),
        ("GET", "/api/cargos/grupos", {}, None),
        ("GET", "/api/cargos", {"grupo": "OPERACIONAL", "somenteAtivos": "true", **pagina}, None),
        ("GET", f"/api/cargos/{cargo}", {}, None),
        ("POST", "/api/cargos", {}, {"titulo": "Cargo DAST", "grupo": "GERENCIA"}),
        ("PUT", f"/api/cargos/{cargo}", {}, {"titulo": "Operacional", "grupo": "OPERACIONAL"}),
        ("PATCH", f"/api/cargos/{cargo}/ativar", {}, None),
        ("PATCH", f"/api/cargos/{cargo}/desativar", {}, None),
        ("DELETE", f"/api/cargos/{ids['cargo_livre']}", {}, None),
        ("GET", "/api/contas", pagina, None),
        ("PATCH", f"/api/contas/{ids['conta']}/desativar", {}, None),
        ("PATCH", f"/api/contas/{ids['conta']}/ativar", {}, None),
        ("POST", f"/api/contas/{ids['conta']}/senha-provisoria", {}, None),
        ("GET", "/api/dashboard/admin", {}, None),
        ("GET", "/api/dashboard/funcionario", {}, None),
        ("GET", "/api/escalas", {"estabelecimentoId": est}, None),
        ("POST", "/api/escalas", {}, escala),
        ("PUT", f"/api/escalas/{esc}", {}, {**escala, "nome": "Escala DAST editada"}),
        ("PATCH", f"/api/escalas/{esc}/desativar", {}, None),
        ("GET", "/api/espelho", {"mes": mes, "matricula": mat}, None),
        ("POST", "/api/estabelecimentos", {}, estab),
        ("GET", "/api/estabelecimentos", pagina, None),
        ("GET", "/api/estabelecimentos/opcoes", {}, None),
        ("GET", f"/api/estabelecimentos/{est}/verificacao-da-cadeia", {}, None),
        ("PUT", f"/api/estabelecimentos/{est}", {}, {"nome": "Matriz DAST"}),
        ("GET", "/api/feriados", {"estabelecimentoId": est, "ano": hoje.year}, None),
        ("POST", "/api/feriados", {}, {"estabelecimentoId": est, "data": f"{hoje.year}-08-10",
                                        "nome": "Feriado DAST", "tipo": "FERIADO"}),
        ("DELETE", f"/api/feriados/{ids['feriado']}", {}, None),
        ("GET", "/api/ferias", {"funcionarioId": ids["vitima"]}, None),
        ("GET", "/api/ferias/ocorrencias", {"funcionarioId": ids["vitima"]}, None),
        ("POST", "/api/ferias", {}, {"funcionarioId": ids["vitima"], "inicio": futuro, "fim": fim}),
        ("POST", f"/api/ferias/{ids['ferias']}/cancelamento", {},
         {"efetivoDesde": str(hoje + timedelta(days=20)), "motivo": "CORRECAO_CADASTRAL"}),
        ("POST", "/api/funcionarios", {}, pessoa),
        ("GET", "/api/funcionarios", {"ativo": "true", **pagina}, None),
        ("GET", f"/api/funcionarios/{ids['vitima']}", {}, None),
        ("PUT", f"/api/funcionarios/{ids['vitima']}", {}, {"nome": "Outra Pessoa Ficticia"}),
        ("PATCH", "/api/funcionarios/estabelecimento", {}, {"estabelecimentoId": est,
                                                             "funcionarioIds": [ids["vitima"]]}),
        ("PATCH", f"/api/funcionarios/{ids['vitima']}/desativar", {}, None),
        ("PATCH", f"/api/funcionarios/{ids['vitima']}/ativar", {}, None),
        ("PATCH", f"/api/funcionarios/{ids['vitima']}/senha", {}, {"novaSenha": "Outra-senha-1234"}),
        ("POST", f"/api/funcionarios/{ids['vitima']}/senha-provisoria", {}, None),
        ("POST", "/api/ponto/inclusoes", {}, {"marcacoes": marcacoes, "justificativa": justificativa}),
        ("POST", "/api/ponto/inclusoes/periodo", {}, {"escalaId": ids["escala_ativa"],
                                                       "inicio": str(hoje - timedelta(days=14)),
                                                       "fim": str(hoje - timedelta(days=3)),
                                                       "justificativa": justificativa}),
        ("GET", "/api/ponto/inclusoes", pagina, None),
        ("GET", f"/api/ponto/inclusoes/{mat}", pagina, None),
        ("GET", "/api/permissoes/minhas", {}, None),
        ("GET", "/api/permissoes/recursos", {}, None),
        ("GET", "/api/permissoes/recursos/FUNCIONARIO_CRUD", {}, None),
        ("PUT", "/api/permissoes/recursos/FUNCIONARIO_CRUD", {}, {"perfis": ["ADMIN", "RH"]}),
        ("GET", "/api/recuperacao-senha/pendentes", {}, None),
        ("POST", f"/api/recuperacao-senha/{ids['recuperacao']}/dispensar", {}, None),
        ("GET", "/api/ponto/tipos-disponiveis", {}, None),
        ("GET", "/api/ponto/pendencias", {}, None),
        ("GET", f"/api/ponto/pendencias/{mat}", {}, None),
        ("GET", "/api/ponto/pendencias-da-equipe", pagina, None),
        ("POST", "/api/ponto/bater", {}, {"tipoMarcacao": "ENTRADA", "nomeLocal": "Sede",
                                           "latitude": -3.1, "longitude": -60.0}),
        ("GET", "/api/ponto/registros", pagina, None),
        ("GET", "/api/ponto/resumo", {"filtro": "week", "matricula": mat, "dataInicio": ontem,
                                       "dataFim": str(hoje)}, None),
        ("GET", "/api/ponto/tratamentos/marcacoes", {"matricula": mat, **pagina}, None),
        ("POST", "/api/ponto/tratamentos", {}, {"matricula": mat, "desconsiderar": [], "incluir": marcacoes,
                                                 "motivo": justificativa}),
    ]


def digito(numeros, pesos):
    resto = sum(int(n) * p for n, p in zip(numeros, pesos)) % 11
    return "0" if resto < 2 else str(11 - resto)


def cpf(base):
    """CPF fictício com dígitos válidos; nunca vai para o log."""
    for tamanho in (9, 10):
        base += digito(base, range(tamanho + 1, 1, -1))
    return base


def cnpj(base):
    pesos = [6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2]
    base += digito(base, pesos[1:])
    return base + digito(base, pesos)


def normalizar(caminho):
    return re.sub(r"\{[^}]+\}|(?<=/)(\d+|DAST\d+|FUNCIONARIO_CRUD)(?=/|$)", "{}", caminho)


def rotas_do_codigo():
    achadas = set()
    for arquivo in CONTROLADORES.glob("*.java"):
        texto = arquivo.read_text(encoding="utf-8")
        base = re.search(r'@RequestMapping\(\s*"([^"]+)"', texto)
        for verbo, caminho in re.findall(r'@(Get|Post|Put|Patch|Delete)Mapping(?:\(\s*"([^"]*)")?', texto):
            achadas.add((verbo.upper(), normalizar((base.group(1) if base else "") + caminho)))
    return achadas


def conferir_contrato():
    ids = dict.fromkeys(("estabelecimento", "cargo", "cargo_livre", "cargo_ativo", "escala", "escala_ativa", "conta", "vitima",
                         "feriado", "ferias", "recuperacao"), 1) | {"matricula": "DAST001"}
    conhecidas = {(m, normalizar(c)) for m, c, _, _ in rotas(ids)}
    conhecidas |= {(m, normalizar(c)) for m, c in FORA_DA_VARREDURA}
    faltando = sorted(rotas_do_codigo() - conhecidas)
    if faltando:
        lista = "\n".join(f"  {m} {c}" for m, c in faltando)
        sys.exit(f"Rotas do código fora do contrato do DAST (inclua em rotas() ou FORA_DA_VARREDURA):\n{lista}")
    print(f"Contrato cobre as {len(rotas_do_codigo())} rotas do código.")


def docker(*args, **kwargs):
    return subprocess.run(["docker", *args], check=True, capture_output=True, text=True, **kwargs).stdout


def api(base, metodo, caminho, corpo=None, token=None):
    pedido = urllib.request.Request(base + caminho, method=metodo,
                                    data=None if corpo is None else json.dumps(corpo).encode())
    pedido.add_header("Content-Type", "application/json")
    if token:
        pedido.add_header("Authorization", f"Bearer {token}")
    abridor = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    try:
        with abridor.open(pedido, timeout=30) as resposta:
            texto = resposta.read().decode()
    except urllib.error.HTTPError as erro:
        sys.exit(f"Carga inicial falhou: {metodo} {caminho} -> {erro.code} {erro.read().decode()[:200]}")
    return json.loads(texto) if texto.startswith(("{", "[")) else texto


def entrar(base, login, senha_provisoria):
    """Entra com a senha provisória, troca e devolve o token da sessão nova."""
    token = api(base, "POST", "/api/auth/login", {"login": login, "senha": senha_provisoria})["token"]
    nova = f"Dast-{secrets.token_hex(8)}-Aa1"
    return api(base, "POST", "/api/auth/trocar-senha",
               {"senhaAtual": senha_provisoria, "novaSenha": nova}, token)["token"]


def subir(imagem):
    senha_dono, senha_app = f"dono-{secrets.token_hex(8)}", f"app-{secrets.token_hex(8)}"
    senha_admin = f"Admin-dast-{secrets.token_hex(6)}-Aa1"
    docker("network", "create", REDE)
    docker("run", "-d", "--name", PG, "--network", REDE, "-e", f"POSTGRES_PASSWORD={senha_dono}",
           "postgres:17-alpine")
    for _ in range(60):
        if subprocess.run(["docker", "exec", PG, "pg_isready", "-U", "postgres", "-h", "127.0.0.1"],
                          capture_output=True).returncode == 0:
            break
        time.sleep(1)
    docker("exec", PG, "psql", "-U", "postgres", "-v", "ON_ERROR_STOP=1", "-c",
           f"CREATE ROLE registro_ponto_app LOGIN PASSWORD '{senha_app}' NOSUPERUSER NOCREATEDB NOCREATEROLE")
    ambiente = {
        "JWT_SECRET": base64.b64encode(secrets.token_bytes(48)).decode(), "ADMIN_SENHA_INICIAL": senha_admin,
        "DB_URL": f"jdbc:postgresql://{PG}:5432/postgres?connectTimeout=5&socketTimeout=30",
        "DB_USER": "registro_ponto_app", "DB_PASSWORD": senha_app,
        "DB_OWNER_USER": "postgres", "DB_OWNER_PASSWORD": senha_dono,
        # Limites de tentativa afrouxados SÓ aqui: com eles o ZAP receberia 429 e não testaria o login.
        # Quem prova o limite é o smoke-da-imagem.sh.
        "APP_LOGIN_PORIP_LIMITE": "1000000", "APP_LOGIN_PORLOGINEIP_LIMITE": "1000000",
        "APP_LOGIN_PORLOGIN_LIMITE": "1000000", "APP_ESQUECISENHA_PORIP_LIMITE": "1000000",
        # Ligada SÓ aqui, para a varredura alcançar as rotas de inclusão de marcação.
        "TRATAMENTO_INCLUSAO_PELO_FUNCIONARIO": "true",
    }
    variaveis = [item for chave, valor in ambiente.items() for item in ("-e", f"{chave}={valor}")]
    docker("run", "-d", "--name", APP, "--network", REDE, "-p", "127.0.0.1::8080", *variaveis, imagem)
    base = "http://" + docker("port", APP, "8080/tcp").split("\n")[0].strip()
    abridor = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    for _ in range(120):
        try:
            abridor.open(base + "/actuator/health/readiness", timeout=5)
            return base, senha_admin
        except OSError:
            time.sleep(1)
    sys.exit("A aplicação não ficou pronta:\n" + docker("logs", "--tail", "30", APP))


def semear(base, senha_admin):
    """Cria o mínimo para as rotas responderem 2xx e devolve os ids e os tokens dos perfis."""
    hoje = date.today()
    admin = entrar(base, "admin", senha_admin)
    est = api(base, "POST", "/api/estabelecimentos", {
        "nome": "Matriz DAST", "documento": cnpj("110000000001"), "endereco": "Rua Zero, 0",
        "fuso": "America/Sao_Paulo"}, admin)["id"]
    cargo = api(base, "GET", "/api/cargos?grupo=OPERACIONAL", token=admin)[0]["id"]  # vem das migrações
    # Há no máximo um cargo por tipo: GERENCIA fica vaga para o POST e LIDERANCA, sem uso, para o DELETE.
    api(base, "DELETE", f"/api/cargos/{api(base, 'GET', '/api/cargos?grupo=GERENCIA', token=admin)[0]['id']}",
        token=admin)
    cargo_livre = api(base, "GET", "/api/cargos?grupo=LIDERANCA", token=admin)[0]["id"]
    # O cargo principal é desativado na varredura; o cadastro de funcionário usa outro, que segue ativo.
    cargo_ativo = api(base, "GET", "/api/cargos?grupo=ADMINISTRATIVO", token=admin)[0]["id"]
    horarios = {"estabelecimentoId": est, "entrada": "08:00", "saidaIntervalo": "12:00",
                "retornoIntervalo": "13:00", "saidaFinal": "17:00"}
    escala = api(base, "POST", "/api/escalas", {**horarios, "nome": "Comercial"}, admin)["id"]
    # A outra escala é desativada pelo administrador antes de o funcionário declarar o período.
    escala_ativa = api(base, "POST", "/api/escalas", {**horarios, "nome": "Escala fixa"}, admin)["id"]
    pessoas, senha = {}, f"Provisoria-{secrets.token_hex(6)}-Aa1"
    for matricula, base_cpf, perfil in (("DAST001", "100000001", "FUNCIONARIO"), ("DAST002", "200000002", "FUNCIONARIO"),
                                        ("DAST003", "300000003", "AUDITOR")):
        pessoas[matricula] = api(base, "POST", "/api/funcionarios", {
            "matricula": matricula, "nome": "Pessoa Ficticia", "cargaHorariaSemanal": 44, "cargoId": cargo,
            "cpf": cpf(base_cpf), "estabelecimentoId": est, "senha": senha, "perfil": perfil,
            "primeiroDiaDeTrabalho": str(date.today() - timedelta(days=30))}, admin)["id"]
    # A vítima (DAST002) recebe as rotas que desativam ou trocam senha: a sessão de quem ataca sobrevive.
    # /api/contas só lista contas sem funcionário e a API não cria outra: a segunda conta, alvo dessas
    # rotas, entra direto no banco descartável.
    docker("exec", PG, "psql", "-U", "postgres", "-v", "ON_ERROR_STOP=1", "-c",
           "INSERT INTO usuarios (login, senha, perfil, ativo, senha_provisoria) "
           "SELECT 'conta-dast', senha, 'RH', true, true FROM usuarios WHERE login = 'admin'")
    conta = next(c["id"] for c in api(base, "GET", "/api/contas", token=admin) if c["login"] == "conta-dast")
    # Agosto não tem feriado nacional, que a API recusa repetir.
    feriado = api(base, "POST", "/api/feriados", {"estabelecimentoId": est, "data": f"{hoje.year}-08-11",
                                                   "nome": "Feriado semeado", "tipo": "FERIADO"}, admin)["id"]
    ferias = api(base, "POST", "/api/ferias", {"funcionarioId": pessoas["DAST002"],
                                                "inicio": str(hoje + timedelta(days=20)),
                                                "fim": str(hoje + timedelta(days=25))}, admin)["id"]
    funcionario, auditor = entrar(base, "DAST001", senha), entrar(base, "DAST003", senha)
    # Depois do login, que encerraria o pedido, e numa conta cuja senha a varredura não troca.
    api(base, "POST", "/api/auth/esqueci-senha", {"login": "DAST003"})
    recuperacao = api(base, "GET", "/api/recuperacao-senha/pendentes", token=admin)[0]["id"]
    ids = {"estabelecimento": est, "cargo": cargo, "cargo_livre": cargo_livre, "cargo_ativo": cargo_ativo, "escala": escala,
           "escala_ativa": escala_ativa, "conta": conta, "vitima": pessoas["DAST002"], "matricula": "DAST001",
           "feriado": feriado, "ferias": ferias, "recuperacao": recuperacao}
    return ids, {"administrador": admin, "funcionario": funcionario, "auditor": auditor}


def contrato(ids):
    caminhos = {}
    for metodo, caminho, consulta, corpo in rotas(ids):
        operacao = {"responses": {"200": {"description": "ok"}}, "parameters": [
            {"name": nome, "in": "query", "required": True, "example": valor,
             "schema": {"type": "integer" if isinstance(valor, int) else "string"}}
            for nome, valor in consulta.items()]}
        if corpo is not None:
            operacao["requestBody"] = {"content": {"application/json": {
                "schema": {"type": "object"}, "example": corpo}}}
        caminhos.setdefault(caminho, {})[metodo.lower()] = operacao
    return {"openapi": "3.0.3", "info": {"title": "DAST", "version": "1"},
            "servers": [{"url": f"http://{APP}:8080"}], "paths": caminhos}


def atacar(perfil, token, ids, pasta):
    (pasta / "openapi.json").write_text(json.dumps(contrato(ids)), encoding="utf-8")
    relatorio = f"relatorio-{perfil}.json"
    regra = "-config replacer.full_list(0)"
    ajustes = (f"{regra}.description=sessao {regra}.enabled=true {regra}.matchtype=REQ_HEADER "
               f"{regra}.matchstr=Authorization {regra}.regex=false {regra}.replacement='Bearer {token}' "
               f"-config scanner.maxScanDurationInMins={MINUTOS_POR_PERFIL}")
    # A saída do ZAP cita rota vulnerável: vai para arquivo e não para o log público.
    with open(pasta / f"zap-{perfil}.log", "w", encoding="utf-8") as saida:
        codigo = subprocess.run(
            ["docker", "run", "--rm", "--network", REDE, "-v", f"{pasta}:/zap/wrk:rw", ZAP_IMAGEM,
             "zap-api-scan.py", "-t", "openapi.json", "-f", "openapi", "-I", "-J", relatorio, "-z", ajustes],
            stdout=saida, stderr=subprocess.STDOUT, timeout=(MINUTOS_POR_PERFIL + 10) * 60).returncode
    if codigo != 0 or not (pasta / relatorio).exists():
        sys.exit(f"O ZAP não concluiu a varredura como {perfil} (código {codigo}).")
    return json.loads((pasta / relatorio).read_text(encoding="utf-8"))


def acessos():
    """(método, caminho, status) de cada chamada à API registrada pela aplicação."""
    for linha in docker("logs", APP).splitlines():
        try:
            registro = json.loads(linha)
            yield registro["metodo"], registro["caminho"], int(registro["status"])
        except (ValueError, KeyError, TypeError):
            continue


def julgar(relatorios, chamadas, ids):
    detalhar = os.environ.get("DAST_DETALHE") == "1"
    ignorados = {l.split()[0] for l in EXCECOES.read_text(encoding="utf-8").splitlines()
                 if l.strip() and not l.startswith("#")}
    graves = 0
    for perfil, relatorio in relatorios.items():
        alertas = [a for site in relatorio["site"] for a in site["alerts"]]
        por_risco = [sum(1 for a in alertas if int(a["riskcode"]) == r) for r in (3, 2, 1, 0)]
        print(f"Como {perfil}: alto={por_risco[0]} médio={por_risco[1]} baixo={por_risco[2]} info={por_risco[3]}")
        for alerta in alertas:
            ref = alerta.get("alertRef", alerta["pluginid"])
            if int(alerta["riskcode"]) >= RISCO_QUE_REPROVA and ref not in ignorados:
                graves += 1
            if detalhar:
                onde = ", ".join(f"{i['method']} {i['uri']}" for i in alerta["instances"][:3])
                print(f"    [{alerta['riskdesc']}] {ref} {alerta['name']}: {onde}")

    do_contrato = {(m, normalizar(c)) for m, c, _, _ in rotas(ids)}
    alcancadas = {(m, normalizar(c)) for m, c, s in chamadas if 200 <= s < 300} & do_contrato
    fracao = len(alcancadas) / len(do_contrato)
    print(f"Chamadas à API: {len(chamadas)}; 2xx: {sum(1 for c in chamadas if 200 <= c[2] < 300)}; "
          f"401: {sum(1 for c in chamadas if c[2] == 401)}; 500: {sum(1 for c in chamadas if c[2] == 500)}")
    print(f"Rotas com 2xx: {len(alcancadas)} de {len(do_contrato)} ({fracao:.0%}, mínimo {COBERTURA_MINIMA:.0%})")
    if detalhar:
        print("    sem 2xx:", sorted(do_contrato - alcancadas))
        erros = Counter((m, normalizar(c)) for m, c, s in chamadas if s >= 500)
        print("    com 5xx:", dict(erros))
    if graves:
        sys.exit(f"Reprovado: {graves} alerta(s) de risco alto sem exceção. Reproduza com DAST_DETALHE=1.")
    ok = sum(1 for c in chamadas if 200 <= c[2] < 300)
    if sum(1 for c in chamadas if c[2] == 401) > ok:
        sys.exit("Reprovado: mais 401 que 2xx; o ZAP perdeu a sessão e não testou o que importa.")
    if fracao < COBERTURA_MINIMA:
        sys.exit("Reprovado: a varredura cobriu pouco; um resultado sem alertas não vale.")
    print("DAST ativo: tudo certo.")


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    conferir_contrato()
    if sys.argv[1] == "--so-contrato":
        return
    pasta = Path(tempfile.mkdtemp())
    pasta.chmod(0o777)  # o ZAP roda com outro usuário dentro do contêiner
    try:
        base, senha_admin = subir(sys.argv[1])
        ids, tokens = semear(base, senha_admin)
        desde = sum(1 for _ in acessos())
        relatorios = {perfil: atacar(perfil, token, ids, pasta) for perfil, token in tokens.items()}
        julgar(relatorios, list(acessos())[desde:], ids)
    finally:
        subprocess.run(["docker", "rm", "-f", APP, PG], capture_output=True)
        subprocess.run(["docker", "network", "rm", REDE], capture_output=True)
        shutil.rmtree(pasta, ignore_errors=True)


if __name__ == "__main__":
    main()
