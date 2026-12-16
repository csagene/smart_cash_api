package mz.co.bancosmart.identity.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "bancosmart.scvd")
public class ScvdProperties {

    /**
     * Modo de operação dos endpoints já conhecidos (Auth, FAE Lookup, Biometria): "real" ou "mock".
     */
    private String mode = "real";

    /**
     * Modo de operação dos endpoints de Pedidos de Fixação no SCVD (Submeter, Listar, Aprovar, Rejeitar):
     * "mock" por defeito até recebermos os curls oficiais; mudar para "real" assim que configurados.
     */
    private String fixationMode = "mock";

    private String baseUrl = "https://scvd-mobile-api.rsig.gov.mz/scvd/services/api/v1.0";
    private String authPath = "/authws/oauth/token";
    private String biometricValidatePath = "/biometricws/biometric/validate-document";
    private String publicEmployeePath = "/pews/sngrhpublicemployee/findPublicEmployeeDetailsAssignmentByNuit/{nuit}";

    // Endpoints de Gestão de Pedidos de Fixação no SCVD (configuráveis via variáveis de ambiente)
    private String fixationSubmitPath = "/fixationws/fixation/submit";
    private String fixationListByNuitPath = "/fixationws/fixation/by-nuit/{nuit}";
    private String fixationApprovePath = "/fixationws/fixation/{orderId}/approve";
    private String fixationRejectPath = "/fixationws/fixation/{orderId}/reject";

    private String basicAuth = "c2N2ZC1pbnBzOnNjdmRpbnBz";
    private String username = "000000000";
    private String password = "scvd2022";

    public String getMode() { return mode; }
    public void setMode(String mode) { this.mode = mode; }

    public String getFixationMode() { return fixationMode; }
    public void setFixationMode(String fixationMode) { this.fixationMode = fixationMode; }

    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }

    public String getAuthPath() { return authPath; }
    public void setAuthPath(String authPath) { this.authPath = authPath; }

    public String getBiometricValidatePath() { return biometricValidatePath; }
    public void setBiometricValidatePath(String biometricValidatePath) { this.biometricValidatePath = biometricValidatePath; }

    public String getPublicEmployeePath() { return publicEmployeePath; }
    public void setPublicEmployeePath(String publicEmployeePath) { this.publicEmployeePath = publicEmployeePath; }

    public String getFixationSubmitPath() { return fixationSubmitPath; }
    public void setFixationSubmitPath(String fixationSubmitPath) { this.fixationSubmitPath = fixationSubmitPath; }

    public String getFixationListByNuitPath() { return fixationListByNuitPath; }
    public void setFixationListByNuitPath(String fixationListByNuitPath) { this.fixationListByNuitPath = fixationListByNuitPath; }

    public String getFixationApprovePath() { return fixationApprovePath; }
    public void setFixationApprovePath(String fixationApprovePath) { this.fixationApprovePath = fixationApprovePath; }

    public String getFixationRejectPath() { return fixationRejectPath; }
    public void setFixationRejectPath(String fixationRejectPath) { this.fixationRejectPath = fixationRejectPath; }

    public String getBasicAuth() { return basicAuth; }
    public void setBasicAuth(String basicAuth) { this.basicAuth = basicAuth; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
}
