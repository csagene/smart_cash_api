package mz.co.bancosmart.credit.integration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuração externa da integração com o Gateway de Fixação de Descontos (172.31.4.151:8081).
 */
@Component
@ConfigurationProperties(prefix = "bancosmart.fixation-gateway")
public class FixationGatewayProperties {

    private boolean enabled = false;
    private String baseUrl = "http://172.31.4.151:8081/gatewayapi/services/api/v1.0";
    private String basicAuth = "MzExMDUyZjgtMjVhYy00NmRhLWIxOGUtNjEyMjA4ZWI5Mjc5OjAwNGE3NzRlLWFhZTgtNDgyMi1iYzY4LTk1NjcwZjg3ODc2Zg==";
    private String transactionCode = "001";
    private String deductionCode = "527";
    private String operatingType = "C";
    private String bankPrefix = "BSM";
    private long pollFixedDelayMs = 120000L;
    private boolean autoDisburseOnFixed = false;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }

    public String getBasicAuth() { return basicAuth; }
    public void setBasicAuth(String basicAuth) { this.basicAuth = basicAuth; }

    public String getTransactionCode() { return transactionCode; }
    public void setTransactionCode(String transactionCode) { this.transactionCode = transactionCode; }

    public String getDeductionCode() { return deductionCode; }
    public void setDeductionCode(String deductionCode) { this.deductionCode = deductionCode; }

    public String getOperatingType() { return operatingType; }
    public void setOperatingType(String operatingType) { this.operatingType = operatingType; }

    public String getBankPrefix() { return bankPrefix; }
    public void setBankPrefix(String bankPrefix) { this.bankPrefix = bankPrefix; }

    public long getPollFixedDelayMs() { return pollFixedDelayMs; }
    public void setPollFixedDelayMs(long pollFixedDelayMs) { this.pollFixedDelayMs = pollFixedDelayMs; }

    public boolean isAutoDisburseOnFixed() { return autoDisburseOnFixed; }
    public void setAutoDisburseOnFixed(boolean autoDisburseOnFixed) { this.autoDisburseOnFixed = autoDisburseOnFixed; }
}
