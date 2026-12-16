package mz.co.bancosmart.credit.integration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "bancosmart.bank-ecosystem")
public class BankEcosystemProperties {

    /**
     * Modo de integração com GED e AML/KYC do Banco Smart: "mock" (padrão) ou "real" (VPN IPsec / mTLS).
     */
    private String mode = "mock";
    private String gedBaseUrl = "https://ged.internal.bancosmart.co.mz";
    private String gedUploadPath = "/api/v1/documents/ingest";
    private String amlBaseUrl = "https://aml.internal.bancosmart.co.mz";
    private String amlScreenPath = "/api/v1/screening/evaluate";
    private String apiKey = "dev-bank-ecosystem-key";

    public String getMode() { return mode; }
    public void setMode(String mode) { this.mode = mode; }

    public String getGedBaseUrl() { return gedBaseUrl; }
    public void setGedBaseUrl(String gedBaseUrl) { this.gedBaseUrl = gedBaseUrl; }

    public String getGedUploadPath() { return gedUploadPath; }
    public void setGedUploadPath(String gedUploadPath) { this.gedUploadPath = gedUploadPath; }

    public String getAmlBaseUrl() { return amlBaseUrl; }
    public void setAmlBaseUrl(String amlBaseUrl) { this.amlBaseUrl = amlBaseUrl; }

    public String getAmlScreenPath() { return amlScreenPath; }
    public void setAmlScreenPath(String amlScreenPath) { this.amlScreenPath = amlScreenPath; }

    public String getApiKey() { return apiKey; }
    public void setApiKey(String apiKey) { this.apiKey = apiKey; }
}
