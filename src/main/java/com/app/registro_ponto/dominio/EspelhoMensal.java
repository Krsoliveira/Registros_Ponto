package com.app.registro_ponto.dominio;

import com.app.registro_ponto.modelo.RegistroPonto.TipoMarcacao;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

/**
 * O conteúdo do espelho de ponto de um mês (#231), sem nada sobre como ele é desenhado. Dado que o
 * cadastro não tem fica nulo. Não há coordenada nem local de propósito (RN-11 da spec).
 *
 * @param parcial o mês ainda não acabou: os números vão até o momento da emissão
 */
public record EspelhoMensal(
        Identificacao identificacao,
        YearMonth mes,
        LocalDateTime emissao,
        boolean parcial,
        List<Dia> dias,
        Totais totais) {

    /** Empregador, trabalhador e jornada contratual como estão no cadastro na emissão. */
    public record Identificacao(
            String empregadorNome,
            String empregadorDocumento,
            Long funcionarioId,
            String nome,
            String matricula,
            String cpf,
            String cargo,
            LocalDate primeiroDiaDeTrabalho,
            String turno,
            BigDecimal cargaSemanal,
            PadraoDeJornada padrao) {

        /** Sem o texto padrão do record: ele levaria o CPF e o nome para onde fosse impresso. */
        @Override
        public String toString() {
            return "Identificacao[funcionarioId=" + funcionarioId + "]";
        }
    }

    /** Um dia do mês, até hoje. As horas desconsideradas não entram em {@code trabalhado}. */
    public record Dia(
            LocalDate data,
            List<Marca> marcas,
            double trabalhado,
            double esperado,
            List<String> avisos) {}

    /** Uma marcação como aparece no espelho; o motivo só existe na desconsiderada. */
    public record Marca(
            LocalDateTime hora,
            TipoMarcacao tipo,
            boolean incluida,
            boolean desconsiderada,
            String motivo) {}

    /**
     * Totais do mês e o saldo do banco de horas no fim dele.
     *
     * @param saldoAcumulado trabalhado menos esperado menos compensado, desde o primeiro ponto
     */
    public record Totais(
            double trabalhado,
            double esperado,
            double diferenca,
            double compensado,
            double saldoAcumulado) {}
}
