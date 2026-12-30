package mz.co.bancosmart.credit.integration;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Gerador embutido de Referência Bancária do Banco Smart para Fixação de Descontos.
 * Formato compatível com o Gateway de Fixação: <PREFIXO_3><NUIT_9>CR<ddMMyy><SEQ_3>
 * Exemplo: BSM100379120CR231226001
 */
@Component
public class BankReferenceGenerator {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("ddMMyy");
    private static final DateTimeFormatter MONTH_YEAR_FMT = DateTimeFormatter.ofPattern("MMyyyy");

    private final FixationGatewayProperties properties;
    private final AtomicInteger sequence = new AtomicInteger(1);

    public BankReferenceGenerator(FixationGatewayProperties properties) {
        this.properties = properties;
    }

    public String generate(String nuit) {
        String prefix = (properties.getBankPrefix() == null || properties.getBankPrefix().isBlank())
                ? "BSM"
                : properties.getBankPrefix().trim().toUpperCase();
        String cleanNuit = (nuit == null ? "000000000" : nuit.replaceAll("\\D", ""));
        if (cleanNuit.length() > 9) {
            cleanNuit = cleanNuit.substring(0, 9);
        }
        String datePart = LocalDate.now().format(DATE_FMT);
        int seq = sequence.getAndUpdate(n -> (n >= 999) ? 1 : n + 1);
        return String.format("%s%sCR%s%03d", prefix, cleanNuit, datePart, seq);
    }

    public String computeStartDateMmYyyy() {
        return YearMonth.now().plusMonths(1).format(MONTH_YEAR_FMT);
    }

    public String computeEndDateMmYyyy(int termMonths) {
        int safeTerm = Math.max(1, termMonths);
        return YearMonth.now().plusMonths(safeTerm).format(MONTH_YEAR_FMT);
    }
}
