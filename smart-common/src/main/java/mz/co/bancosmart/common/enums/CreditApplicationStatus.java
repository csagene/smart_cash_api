package mz.co.bancosmart.common.enums;

public enum CreditApplicationStatus {
    SIMULATED,
    PENDING_AML_KYC,
    MRF_PREVENTIVE_BLOCK,
    AWAITING_FAE_WEB_APPROVAL,
    AWAITING_PHYSICAL_GUARANTEE,
    APPROVED_BY_FAE,
    REJECTED_BY_FAE,
    MRF_CONFIRMED,
    DISBURSED,
    FAILED
}
