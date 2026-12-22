package mz.co.bancosmart.identity.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "bancosmart.scvd")
public class ScvdProperties {

    /**
     * Modo de operação do SCVD ("real" ou "mock").
     */
    private String mode = "real";

    /**
     * Modo de operação dos pedidos de fixação: "scad" (padrão — usa Código de Crédito SCAD),
     * "mock" ou "mrf" (desactivado enquanto endpoint MRF #6 devolver HTTP 500).
     */
    private String fixationMode = "scad";

    /**
     * Activa chamadas ao endpoint MRF oficial por NUIT e código do banco (bankCode).
     */
    private boolean mrfEnabled = true;

    /**
     * Código do banco no MRF/e-SISTAFE (ex.: 527).
     */
    private String bankCode = "527";

    /**
     * Base URL do SCVD Gateway (ex.: http://172.31.4.239:8085/scvd/services/api/v1.0 ou https://scvd-mobile-api.rsig.gov.mz/scvd/services/api/v1.0).
     */
    private String baseUrl = "http://172.31.4.239:8085/scvd/services/api/v1.0";

    private int connectTimeoutSeconds = 10;
    private int readTimeoutSeconds = 35;

    // 1. OAuth2 & Biometria
    private String authPath = "/authws/oauth/token";
    private String biometricValidatePath = "/biometricws/biometric/validate-document";

    // 2, 3, 4. Código de Crédito SCAD (Generate / Query / Validate)
    private String scadGeneratePath = "/pews/scad/tokens/generate";
    private String scadQueryPath = "/pews/scad/tokens/query";
    private String scadValidatePath = "/pews/scad/tokens/validate";

    // 5. Dados do FAE + Rendimento Mensal (SNGRH + MEX)
    private String publicEmployeePath = "/pews/sngrhpublicemployee/findPublicEmployeeDetailsAssignmentWithEarningsByNuit/{nuit}";

    // 6 & 7. Pedidos de Fixação & Aprovação de Conformidade (MRF por NUIT e Código do Banco)
    private String mrfPendingConformancePath = "/pews/mrfpublicemployee/fetchFixationFileDetailConformanceByNuitAndBankCode/{nuit}/{bankCode}";
    private String mrfApproveConformancePath = "/pews/mrfpublicemployee/updateFixationFileDetailWithApprovedConformance";

    // Submissão de fixação (configurável quando disponibilizado)
    private String fixationSubmitPath = "/fixationws/fixation/submit";

    private String basicAuth = "c2N2ZC1hcGk6c2N2ZGFwaQ==";
    private String username = "000000000";
    private String password = "scvd2022";

    public String getMode() { return mode; }
    public void setMode(String mode) { this.mode = mode; }

    public String getFixationMode() { return fixationMode; }
    public void setFixationMode(String fixationMode) { this.fixationMode = fixationMode; }

    public boolean isMrfEnabled() { return mrfEnabled; }
    public void setMrfEnabled(boolean mrfEnabled) { this.mrfEnabled = mrfEnabled; }

    public String getBankCode() { return bankCode; }
    public void setBankCode(String bankCode) { this.bankCode = bankCode; }

    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }

    public int getConnectTimeoutSeconds() { return connectTimeoutSeconds; }
    public void setConnectTimeoutSeconds(int connectTimeoutSeconds) { this.connectTimeoutSeconds = connectTimeoutSeconds; }

    public int getReadTimeoutSeconds() { return readTimeoutSeconds; }
    public void setReadTimeoutSeconds(int readTimeoutSeconds) { this.readTimeoutSeconds = readTimeoutSeconds; }

    public String getAuthPath() { return authPath; }
    public void setAuthPath(String authPath) { this.authPath = authPath; }

    public String getBiometricValidatePath() { return biometricValidatePath; }
    public void setBiometricValidatePath(String biometricValidatePath) { this.biometricValidatePath = biometricValidatePath; }

    public String getScadGeneratePath() { return scadGeneratePath; }
    public void setScadGeneratePath(String scadGeneratePath) { this.scadGeneratePath = scadGeneratePath; }

    public String getScadQueryPath() { return scadQueryPath; }
    public void setScadQueryPath(String scadQueryPath) { this.scadQueryPath = scadQueryPath; }

    public String getScadValidatePath() { return scadValidatePath; }
    public void setScadValidatePath(String scadValidatePath) { this.scadValidatePath = scadValidatePath; }

    public String getPublicEmployeePath() { return publicEmployeePath; }
    public void setPublicEmployeePath(String publicEmployeePath) { this.publicEmployeePath = publicEmployeePath; }

    public String getMrfPendingConformancePath() { return mrfPendingConformancePath; }
    public void setMrfPendingConformancePath(String mrfPendingConformancePath) { this.mrfPendingConformancePath = mrfPendingConformancePath; }

    public String getMrfApproveConformancePath() { return mrfApproveConformancePath; }
    public void setMrfApproveConformancePath(String mrfApproveConformancePath) { this.mrfApproveConformancePath = mrfApproveConformancePath; }

    public String getFixationSubmitPath() { return fixationSubmitPath; }
    public void setFixationSubmitPath(String fixationSubmitPath) { this.fixationSubmitPath = fixationSubmitPath; }

    public String getBasicAuth() { return basicAuth; }
    public void setBasicAuth(String basicAuth) { this.basicAuth = basicAuth; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
}
