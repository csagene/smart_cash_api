package mz.co.bancosmart.identity.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "bancosmart.scvd")
public class ScvdProperties {

    /**
     * Modo de operação: "real" (chama endpoints SCVD oficiais) ou "mock" (offline/dev).
     */
    private String mode = "real";
    private String baseUrl = "https://scvd-mobile-api.rsig.gov.mz/scvd/services/api/v1.0";
    private String authPath = "/authws/oauth/token";
    private String biometricValidatePath = "/biometricws/biometric/validate-document";
    private String publicEmployeePath = "/pews/sngrhpublicemployee/findPublicEmployeeDetailsAssignmentByNuit/{nuit}";
    private String basicAuth = "c2N2ZC1pbnBzOnNjdmRpbnBz";
    private String username = "000000000";
    private String password = "scvd2022";

    public String getMode() { return mode; }
    public void setMode(String mode) { this.mode = mode; }

    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }

    public String getAuthPath() { return authPath; }
    public void setAuthPath(String authPath) { this.authPath = authPath; }

    public String getBiometricValidatePath() { return biometricValidatePath; }
    public void setBiometricValidatePath(String biometricValidatePath) { this.biometricValidatePath = biometricValidatePath; }

    public String getPublicEmployeePath() { return publicEmployeePath; }
    public void setPublicEmployeePath(String publicEmployeePath) { this.publicEmployeePath = publicEmployeePath; }

    public String getBasicAuth() { return basicAuth; }
    public void setBasicAuth(String basicAuth) { this.basicAuth = basicAuth; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
}
