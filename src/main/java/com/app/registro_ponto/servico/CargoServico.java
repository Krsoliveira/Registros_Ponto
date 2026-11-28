package com.app.registro_ponto.servico;

import com.app.registro_ponto.dto.CargoCadastroDTO;
import com.app.registro_ponto.dto.CargoDTO;
import com.app.registro_ponto.dto.GrupoCargoOpcaoDTO;
import com.app.registro_ponto.modelo.Cargo;
import com.app.registro_ponto.modelo.GrupoCargo;
import com.app.registro_ponto.repositorio.CargoRepositorio;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cargo é só o tipo (Gerência, Liderança, Administrativo, Operacional): no máximo um por tipo. O
 * CRUD existe para o administrador manter quais tipos estão em uso e ativos.
 */
@Service
public class CargoServico {

    private static final Logger LOG = LoggerFactory.getLogger(CargoServico.class);

    private final CargoRepositorio cargoRepositorio;
    private final FuncionarioRepositorio funcionarioRepositorio;

    public CargoServico(
            CargoRepositorio cargoRepositorio, FuncionarioRepositorio funcionarioRepositorio) {
        this.cargoRepositorio = cargoRepositorio;
        this.funcionarioRepositorio = funcionarioRepositorio;
    }

    public List<GrupoCargoOpcaoDTO> listarGrupos() {
        return Arrays.stream(GrupoCargo.values())
                .map(g -> new GrupoCargoOpcaoDTO(g.name(), g.getTitulo()))
                .toList();
    }

    /** Uma página de cargos; a contagem de funcionários de toda a página vem numa consulta só. */
    @Transactional(readOnly = true)
    public Page<CargoDTO> listarTodos(boolean somenteAtivos, int pagina, int tamanho) {
        var pedido = PaginacaoDaApi.pedido(pagina, tamanho);
        Page<Cargo> cargos =
                somenteAtivos
                        ? cargoRepositorio.findAllByAtivoTrueOrderByGrupoAsc(pedido)
                        : cargoRepositorio.findAllByOrderByGrupoAsc(pedido);
        return comContagem(cargos);
    }

    @Transactional(readOnly = true)
    public Page<CargoDTO> listarPorGrupo(GrupoCargo grupo, int pagina, int tamanho) {
        return comContagem(
                cargoRepositorio.findAllByGrupoOrderByTituloAsc(
                        grupo, PaginacaoDaApi.pedido(pagina, tamanho)));
    }

    @Transactional(readOnly = true)
    public CargoDTO buscar(Long id) {
        Cargo cargo = existente(id);
        return CargoDTO.de(cargo, funcionarioRepositorio.countByCargoId(id));
    }

    @Transactional
    public CargoDTO cadastrar(CargoCadastroDTO dto) {
        GrupoCargo grupo = GrupoCargo.fromCodigo(dto.getGrupo());
        exigirTipoLivre(grupo);
        Cargo salvo = cargoRepositorio.save(Cargo.doTipo(grupo));
        return CargoDTO.de(salvo, 0);
    }

    /** Troca o tipo do cargo (e, junto, o título): os funcionários vinculados acompanham. */
    @Transactional
    public CargoDTO atualizar(Long id, CargoCadastroDTO dto) {
        Cargo cargo = existente(id);
        GrupoCargo novo = GrupoCargo.fromCodigo(dto.getGrupo());
        if (novo != cargo.getGrupo()) {
            exigirTipoLivre(novo);
            cargo.setGrupo(novo);
            cargo = cargoRepositorio.saveAndFlush(cargo);
        }
        return CargoDTO.de(cargo, funcionarioRepositorio.countByCargoId(id));
    }

    /** Cargo desativado some das escolhas novas; quem já o tem continua com ele. */
    @Transactional
    public CargoDTO definirAtivo(Long id, boolean ativo) {
        Cargo cargo = existente(id);
        cargo.setAtivo(ativo);
        cargo = cargoRepositorio.save(cargo);
        return CargoDTO.de(cargo, funcionarioRepositorio.countByCargoId(id));
    }

    @Transactional
    public void excluir(Long id) {
        Cargo cargo = existente(id);
        long vinculados = funcionarioRepositorio.countByCargoId(id);
        if (vinculados > 0) {
            LOG.warn("Exclusão recusada: o cargo {} tem funcionários vinculados", id);
            throw new CargoEmConflitoException(
                    "Não é possível excluir: há "
                            + vinculados
                            + " funcionário(s) neste cargo. Troque o cargo deles ou desative este.");
        }
        cargoRepositorio.delete(cargo);
    }

    private Cargo existente(Long id) {
        return cargoRepositorio
                .findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Cargo não encontrado."));
    }

    private void exigirTipoLivre(GrupoCargo grupo) {
        if (cargoRepositorio.existsByGrupo(grupo)) {
            throw new CargoEmConflitoException(
                    "Já existe um cargo do tipo " + grupo.getTitulo() + ".");
        }
    }

    private Page<CargoDTO> comContagem(Page<Cargo> cargos) {
        List<Long> ids = cargos.getContent().stream().map(Cargo::getId).toList();
        Map<Long, Long> contagem = new HashMap<>();
        if (!ids.isEmpty()) {
            for (Object[] linha : funcionarioRepositorio.contarPorCargo(ids)) {
                contagem.put((Long) linha[0], (Long) linha[1]);
            }
        }
        return cargos.map(c -> CargoDTO.de(c, contagem.getOrDefault(c.getId(), 0L)));
    }
}
