package mz.co.bancosmart.credit.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import mz.co.bancosmart.common.dto.ApiResponse;
import mz.co.bancosmart.common.security.RbacHelper;
import mz.co.bancosmart.credit.domain.CreditProductEntity;
import mz.co.bancosmart.credit.domain.CreditTypeEntity;
import mz.co.bancosmart.credit.repository.CreditProductRepository;
import mz.co.bancosmart.credit.repository.CreditTypeRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * Parametrização de Tipos de Crédito e Produtos de Crédito (Actuador único: Banco Smart).
 * Inspirado no modelo SNCB (CreditTypeResource + CreditResource), adaptado exclusivamente para o Banco Smart.
 */
@RestController
@RequestMapping("/api/v1")
@CrossOrigin(origins = "*")
@Tag(name = "2. Parametrização de Crédito (Banco Smart)", description = "Gestão de tipos de crédito, produtos, taxas, prazos, limites e taxa de esforço máxima (Actuador único: Banco Smart)")
public class CreditParameterController {

    public static final String INSTITUTION_NAME = "Banco Smart";

    private final CreditTypeRepository creditTypeRepo;
    private final CreditProductRepository productRepo;

    @Value("${bancosmart.security.enforce-rbac:false}")
    private boolean enforceRbac;

    @Value("${bancosmart.security.internal-key:BancoSmart-Internal-Service-Key-2026}")
    private String internalKey;

    public CreditParameterController(CreditTypeRepository creditTypeRepo,
                                     CreditProductRepository productRepo) {
        this.creditTypeRepo = creditTypeRepo;
        this.productRepo = productRepo;
    }

    public record CreditTypeRequest(
            @NotBlank String code,
            @NotBlank String description,
            @NotNull @DecimalMin("0.01") BigDecimal referenceInterestRate,
            @Min(1) int minimumAmortizationTime,
            @Min(1) int maximumAmortizationTime,
            @NotNull @DecimalMin("1.00") BigDecimal maximumEffortRate,
            Boolean active
    ) {}

    public record CreditProductRequest(
            @NotBlank String code,
            @NotBlank String description,
            @NotNull Long creditTypeId,
            @NotNull @DecimalMin("0.01") BigDecimal interestRate,
            @NotNull @DecimalMin("1.00") BigDecimal minimumPrincipal,
            @NotNull @DecimalMin("1.00") BigDecimal maximumPrincipal,
            @Min(1) int minimumPaymentPeriod,
            @Min(1) int maximumPaymentPeriod,
            BigDecimal insurancePercent,
            BigDecimal stampDutyPercent,
            BigDecimal processingFeePercent,
            BigDecimal physicalGuaranteeThreshold,
            Boolean active
    ) {}

    public record StatusToggleRequest(@NotNull Boolean active) {}

    public record CreditTypeMaximumValuesDto(
            Long creditTypeId,
            String creditTypeCode,
            String creditTypeDescription,
            BigDecimal minimumLoanValue,
            BigDecimal maximumLoanValue,
            int minimumPeriodOfPayment,
            int maximumPeriodOfPayment,
            BigDecimal maximumEffortRate,
            BigDecimal minimumInterestRate
    ) {}

    public record CreditProductDto(
            Long id,
            String code,
            String description,
            Long creditTypeId,
            String creditTypeCode,
            String creditTypeDescription,
            String bankName,
            BigDecimal interestRate,
            BigDecimal minimumPrincipal,
            BigDecimal maximumPrincipal,
            int minimumPaymentPeriod,
            int maximumPaymentPeriod,
            BigDecimal insurancePercent,
            BigDecimal stampDutyPercent,
            BigDecimal processingFeePercent,
            BigDecimal physicalGuaranteeThreshold,
            BigDecimal maximumEffortRate,
            boolean active
    ) {}

    public record SimulationCatalogDto(
            String institutionName,
            List<CreditTypeEntity> creditTypes,
            List<CreditProductDto> products
    ) {}

    private CreditProductDto toProductDto(CreditProductEntity p) {
        return new CreditProductDto(
                p.getId(),
                p.getCode(),
                p.getDescription(),
                p.getCreditType().getId(),
                p.getCreditType().getCode(),
                p.getCreditType().getDescription(),
                INSTITUTION_NAME,
                p.getInterestRate(),
                p.getMinimumPrincipal(),
                p.getMaximumPrincipal(),
                p.getMinimumPaymentPeriod(),
                p.getMaximumPaymentPeriod(),
                p.getInsurancePercent(),
                p.getStampDutyPercent(),
                p.getProcessingFeePercent(),
                p.getPhysicalGuaranteeThreshold(),
                p.getCreditType().getMaximumEffortRate(),
                p.isActive()
        );
    }

    // ==================== CATÁLOGO UNIFICADO PARA MOBILE ====================

    @Operation(summary = "Obter Catálogo de Parâmetros para Simulação Mobile",
            description = "Devolve num único pedido todos os tipos de crédito e produtos activos parametrizados do Banco Smart.")
    @GetMapping("/simulations/parameters")
    public ResponseEntity<ApiResponse<SimulationCatalogDto>> getSimulationCatalog() {
        List<CreditTypeEntity> types = creditTypeRepo.findByActiveTrueOrderByIdAsc();
        List<CreditProductDto> products = productRepo.findByActiveTrueOrderByIdAsc()
                .stream()
                .filter(p -> p.getCreditType().isActive())
                .map(this::toProductDto)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(
                "Parâmetros de simulação do Banco Smart carregados com sucesso.",
                new SimulationCatalogDto(INSTITUTION_NAME, types, products)
        ));
    }

    // ==================== TIPOS DE CRÉDITO (SNCB CREDIT_TYPE) ====================

    @Operation(summary = "Listar Tipos de Crédito", description = "Lista os tipos de crédito parametrizados no Banco Smart (Consumo, Automóvel, Habitação, etc.).")
    @GetMapping("/credit-types")
    public ResponseEntity<ApiResponse<List<CreditTypeEntity>>> listCreditTypes(
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        List<CreditTypeEntity> list = includeInactive
                ? creditTypeRepo.findAllByOrderByIdAsc()
                : creditTypeRepo.findByActiveTrueOrderByIdAsc();
        return ResponseEntity.ok(ApiResponse.ok("Tipos de crédito parametrizados.", list));
    }

    @Operation(summary = "Obter Valores Máximos de um Tipo de Crédito",
            description = "Calcula montante mínimo/máximo, prazo mínimo/máximo, menor taxa de juro e taxa de esforço máxima para o tipo de crédito.")
    @GetMapping("/credit-types/{creditTypeId}/maximum-values")
    public ResponseEntity<ApiResponse<CreditTypeMaximumValuesDto>> getMaximumValues(@PathVariable Long creditTypeId) {
        return creditTypeRepo.findById(creditTypeId)
                .map(type -> {
                    List<CreditProductEntity> products = productRepo
                            .findByCreditType_IdAndActiveTrueOrderByInterestRateAsc(creditTypeId);
                    BigDecimal minLoan = products.stream()
                            .map(CreditProductEntity::getMinimumPrincipal)
                            .min(Comparator.naturalOrder())
                            .orElse(BigDecimal.ZERO);
                    BigDecimal maxLoan = products.stream()
                            .map(CreditProductEntity::getMaximumPrincipal)
                            .max(Comparator.naturalOrder())
                            .orElse(BigDecimal.ZERO);
                    int minPeriod = products.stream()
                            .mapToInt(CreditProductEntity::getMinimumPaymentPeriod)
                            .min()
                            .orElse(type.getMinimumAmortizationTime());
                    int maxPeriod = products.stream()
                            .mapToInt(CreditProductEntity::getMaximumPaymentPeriod)
                            .max()
                            .orElse(type.getMaximumAmortizationTime());
                    BigDecimal minRate = products.stream()
                            .map(CreditProductEntity::getInterestRate)
                            .min(Comparator.naturalOrder())
                            .orElse(type.getReferenceInterestRate());

                    CreditTypeMaximumValuesDto dto = new CreditTypeMaximumValuesDto(
                            type.getId(), type.getCode(), type.getDescription(),
                            minLoan, maxLoan, minPeriod, maxPeriod,
                            type.getMaximumEffortRate(), minRate
                    );
                    return ResponseEntity.ok(ApiResponse.ok("Valores máximos consolidados do tipo de crédito.", dto));
                })
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error("Tipo de crédito não encontrado.")));
    }

    @Operation(summary = "Criar Tipo de Crédito (Backoffice)", description = "Regista um novo tipo de crédito no Banco Smart (Requer ROLE_ADMIN).")
    @PostMapping("/credit-types")
    public ResponseEntity<ApiResponse<CreditTypeEntity>> createCreditType(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody CreditTypeRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem parametrizar tipos de crédito."));
        }
        if (req.minimumAmortizationTime() > req.maximumAmortizationTime()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Prazo mínimo não pode ser superior ao prazo máximo."));
        }
        if (creditTypeRepo.findByCodeIgnoreCase(req.code().trim()).isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error("Já existe um tipo de crédito com o código " + req.code()));
        }

        CreditTypeEntity entity = new CreditTypeEntity();
        entity.setCode(req.code().trim().toUpperCase());
        entity.setDescription(req.description().trim());
        entity.setReferenceInterestRate(req.referenceInterestRate());
        entity.setMinimumAmortizationTime(req.minimumAmortizationTime());
        entity.setMaximumAmortizationTime(req.maximumAmortizationTime());
        entity.setMaximumEffortRate(req.maximumEffortRate());
        entity.setActive(req.active() == null || req.active());
        entity.setUpdatedAt(Instant.now());

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Tipo de crédito criado com sucesso.", creditTypeRepo.save(entity)));
    }

    @Operation(summary = "Actualizar Tipo de Crédito (Backoffice)", description = "Actualiza limites, taxa de referência e taxa de esforço máxima (Requer ROLE_ADMIN).")
    @PutMapping("/credit-types/{id}")
    public ResponseEntity<ApiResponse<CreditTypeEntity>> updateCreditType(
            @PathVariable Long id,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody CreditTypeRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem actualizar tipos de crédito."));
        }
        if (req.minimumAmortizationTime() > req.maximumAmortizationTime()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Prazo mínimo não pode ser superior ao prazo máximo."));
        }

        return creditTypeRepo.findById(id)
                .map(entity -> {
                    entity.setCode(req.code().trim().toUpperCase());
                    entity.setDescription(req.description().trim());
                    entity.setReferenceInterestRate(req.referenceInterestRate());
                    entity.setMinimumAmortizationTime(req.minimumAmortizationTime());
                    entity.setMaximumAmortizationTime(req.maximumAmortizationTime());
                    entity.setMaximumEffortRate(req.maximumEffortRate());
                    if (req.active() != null) {
                        entity.setActive(req.active());
                    }
                    entity.setUpdatedAt(Instant.now());
                    return ResponseEntity.ok(ApiResponse.ok("Tipo de crédito actualizado.", creditTypeRepo.save(entity)));
                })
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error("Tipo de crédito não encontrado.")));
    }

    @Operation(summary = "Activar/Desactivar Tipo de Crédito", description = "Altera o estado activo de um tipo de crédito (Requer ROLE_ADMIN).")
    @PatchMapping("/credit-types/{id}/status")
    public ResponseEntity<ApiResponse<CreditTypeEntity>> toggleCreditTypeStatus(
            @PathVariable Long id,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody StatusToggleRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem alterar o estado."));
        }
        return creditTypeRepo.findById(id)
                .map(entity -> {
                    entity.setActive(req.active());
                    entity.setUpdatedAt(Instant.now());
                    return ResponseEntity.ok(ApiResponse.ok("Estado do tipo de crédito actualizado.", creditTypeRepo.save(entity)));
                })
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error("Tipo de crédito não encontrado.")));
    }

    // ==================== PRODUTOS DE CRÉDITO BANCO SMART (SNCB CREDIT) ====================

    @Operation(summary = "Listar Produtos de Crédito do Banco Smart",
            description = "Lista todos os produtos parametrizados do Banco Smart, com filtro opcional por tipo de crédito.")
    @GetMapping("/credit-products")
    public ResponseEntity<ApiResponse<List<CreditProductDto>>> listCreditProducts(
            @RequestParam(required = false) Long creditTypeId,
            @RequestParam(defaultValue = "false") boolean includeInactive) {

        List<CreditProductEntity> entities;
        if (creditTypeId != null) {
            entities = productRepo.findByCreditType_IdAndActiveTrueOrderByInterestRateAsc(creditTypeId);
        } else {
            entities = includeInactive
                    ? productRepo.findAllByOrderByIdAsc()
                    : productRepo.findByActiveTrueOrderByIdAsc();
        }
        List<CreditProductDto> result = entities.stream().map(this::toProductDto).toList();
        return ResponseEntity.ok(ApiResponse.ok("Produtos de crédito do Banco Smart.", result));
    }

    @Operation(summary = "Criar Produto de Crédito Banco Smart (Backoffice)",
            description = "Cria um novo produto de crédito parametrizado exclusivamente para o Banco Smart (Requer ROLE_ADMIN).")
    @PostMapping("/credit-products")
    public ResponseEntity<ApiResponse<CreditProductDto>> createCreditProduct(
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody CreditProductRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem parametrizar produtos de crédito."));
        }
        if (req.minimumPrincipal().compareTo(req.maximumPrincipal()) > 0) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Montante mínimo não pode ser superior ao montante máximo."));
        }
        if (req.minimumPaymentPeriod() > req.maximumPaymentPeriod()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Prazo mínimo não pode ser superior ao prazo máximo."));
        }
        if (productRepo.findByCodeIgnoreCase(req.code().trim()).isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error("Já existe um produto com o código " + req.code()));
        }

        CreditTypeEntity creditType = creditTypeRepo.findById(req.creditTypeId()).orElse(null);
        if (creditType == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("Tipo de crédito indicado não existe."));
        }

        CreditProductEntity entity = new CreditProductEntity();
        applyProductRequest(entity, req, creditType);
        CreditProductEntity saved = productRepo.save(entity);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Produto de crédito Banco Smart criado.", toProductDto(saved)));
    }

    @Operation(summary = "Actualizar Produto de Crédito Banco Smart (Backoffice)",
            description = "Actualiza taxas, montantes mínimo/máximo, prazos e encargos de um produto (Requer ROLE_ADMIN).")
    @PutMapping("/credit-products/{id}")
    public ResponseEntity<ApiResponse<CreditProductDto>> updateCreditProduct(
            @PathVariable Long id,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody CreditProductRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem actualizar produtos de crédito."));
        }
        if (req.minimumPrincipal().compareTo(req.maximumPrincipal()) > 0) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Montante mínimo não pode ser superior ao montante máximo."));
        }
        if (req.minimumPaymentPeriod() > req.maximumPaymentPeriod()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Prazo mínimo não pode ser superior ao prazo máximo."));
        }

        CreditTypeEntity creditType = creditTypeRepo.findById(req.creditTypeId()).orElse(null);
        if (creditType == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("Tipo de crédito indicado não existe."));
        }

        return productRepo.findById(id)
                .map(entity -> {
                    applyProductRequest(entity, req, creditType);
                    return ResponseEntity.ok(ApiResponse.ok("Produto de crédito actualizado.", toProductDto(productRepo.save(entity))));
                })
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error("Produto de crédito não encontrado.")));
    }

    @Operation(summary = "Activar/Desactivar Produto de Crédito", description = "Activa ou desactiva um produto do catálogo do Banco Smart (Requer ROLE_ADMIN).")
    @PatchMapping("/credit-products/{id}/status")
    public ResponseEntity<ApiResponse<CreditProductDto>> toggleCreditProductStatus(
            @PathVariable Long id,
            @RequestHeader(value = RbacHelper.HEADER_ACTOR_ROLE, required = false) String role,
            @RequestHeader(value = RbacHelper.HEADER_INTERNAL_KEY, required = false) String reqInternalKey,
            @Valid @RequestBody StatusToggleRequest req) {

        if (!RbacHelper.isAuthorized(enforceRbac, role, reqInternalKey, internalKey, RbacHelper.ROLE_ADMIN)) {
            return ResponseEntity.status(403).body(ApiResponse.error("Apenas administradores podem alterar o estado."));
        }
        return productRepo.findById(id)
                .map(entity -> {
                    entity.setActive(req.active());
                    entity.setUpdatedAt(Instant.now());
                    return ResponseEntity.ok(ApiResponse.ok("Estado do produto actualizado.", toProductDto(productRepo.save(entity))));
                })
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error("Produto de crédito não encontrado.")));
    }

    private void applyProductRequest(CreditProductEntity entity, CreditProductRequest req, CreditTypeEntity creditType) {
        entity.setCode(req.code().trim().toUpperCase());
        entity.setDescription(req.description().trim());
        entity.setCreditType(creditType);
        entity.setInterestRate(req.interestRate());
        entity.setMinimumPrincipal(req.minimumPrincipal());
        entity.setMaximumPrincipal(req.maximumPrincipal());
        entity.setMinimumPaymentPeriod(req.minimumPaymentPeriod());
        entity.setMaximumPaymentPeriod(req.maximumPaymentPeriod());
        if (req.insurancePercent() != null) entity.setInsurancePercent(req.insurancePercent());
        if (req.stampDutyPercent() != null) entity.setStampDutyPercent(req.stampDutyPercent());
        if (req.processingFeePercent() != null) entity.setProcessingFeePercent(req.processingFeePercent());
        if (req.physicalGuaranteeThreshold() != null) entity.setPhysicalGuaranteeThreshold(req.physicalGuaranteeThreshold());
        if (req.active() != null) entity.setActive(req.active());
        entity.setUpdatedAt(Instant.now());
    }
}
