package com.scxd.gig.catalog.service;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.catalog.dto.FaultTypeDTO;
import com.scxd.gig.catalog.dto.ProcessDTO;
import com.scxd.gig.catalog.dto.ProductDTO;
import com.scxd.gig.catalog.entity.FaultType;
import com.scxd.gig.catalog.entity.ProcessInfo;
import com.scxd.gig.catalog.entity.Product;
import com.scxd.gig.catalog.entity.ProductProcess;
import com.scxd.gig.catalog.repository.FaultTypeRepository;
import com.scxd.gig.catalog.repository.ProcessInfoRepository;
import com.scxd.gig.catalog.repository.ProductProcessRepository;
import com.scxd.gig.catalog.repository.ProductRepository;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 产品、工序与故障分类字典服务。
 *
 * <p>这三类资料全厂共用，不做车间隔离；维护动作仅超级管理员可执行。
 * 产品型号、工序名称会写入调试单快照，字典改名不影响历史单据展示。</p>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CatalogService {

    private final ProductRepository productRepository;

    private final ProcessInfoRepository processInfoRepository;

    private final ProductProcessRepository productProcessRepository;

    private final FaultTypeRepository faultTypeRepository;

    private final CurrentOperatorService currentOperatorService;

    private final AuditService auditService;

    // ------------------------------------------------------------------
    // 产品
    // ------------------------------------------------------------------

    public List<ProductDTO> listProducts(String status) {
        currentOperatorService.current();
        AssetStatus assetStatus = parseStatus(status);
        List<Product> products = null == assetStatus
                ? productRepository.findAllByOrderByIdAsc()
                : productRepository.findByStatusOrderByIdAsc(assetStatus);
        Map<Long, List<Long>> processIdsByProduct = loadProcessIds(products.stream().map(Product::getId).toList());
        return products.stream()
                .map(product -> ProductDTO.of(product, processIdsByProduct.getOrDefault(product.getId(), List.of())))
                .toList();
    }

    @Transactional
    public ProductDTO createProduct(ProductDTO dto) {
        OperatorContext operator = requireAdmin();
        String code = dto.code().trim();
        if (productRepository.existsByCode(code)) {
            throw new ServiceException(String.format("产品编号【%s】已存在", code));
        }
        Product entity = new Product();
        entity.setCode(code);
        entity.setModel(dto.model().trim());
        entity.setStatus(resolveStatus(dto.status(), AssetStatus.ENABLED));
        entity.setCreatedBy(operator.userId());
        entity.setCreatedTime(TimeUtil.now());
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        Product saved = productRepository.save(entity);
        List<Long> processIds = replaceProcesses(saved.getId(), dto.processIds(), operator);
        recordAudit(saved.getCode(), "PRODUCT_CREATE", null, saved.getStatus().name(), dto);
        return ProductDTO.of(saved, processIds);
    }

    @Transactional
    public ProductDTO updateProduct(ProductDTO dto) {
        OperatorContext operator = requireAdmin();
        Product entity = requireProduct(dto.id());
        String code = dto.code().trim();
        if (!entity.getCode().equals(code) && productRepository.existsByCode(code)) {
            throw new ServiceException(String.format("产品编号【%s】已存在", code));
        }
        String previousState = entity.getStatus().name();
        entity.setCode(code);
        entity.setModel(dto.model().trim());
        entity.setStatus(resolveStatus(dto.status(), entity.getStatus()));
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        Product saved = productRepository.save(entity);
        List<Long> processIds = null == dto.processIds()
                ? loadProcessIds(List.of(saved.getId())).getOrDefault(saved.getId(), List.of())
                : replaceProcesses(saved.getId(), dto.processIds(), operator);
        recordAudit(saved.getCode(), "PRODUCT_UPDATE", previousState, saved.getStatus().name(), dto);
        return ProductDTO.of(saved, processIds);
    }

    // ------------------------------------------------------------------
    // 工序
    // ------------------------------------------------------------------

    public List<ProcessDTO> listProcesses(String status) {
        currentOperatorService.current();
        AssetStatus assetStatus = parseStatus(status);
        List<ProcessInfo> processes = null == assetStatus
                ? processInfoRepository.findAllByOrderByIdAsc()
                : processInfoRepository.findByStatusOrderByIdAsc(assetStatus);
        return processes.stream().map(ProcessDTO::of).toList();
    }

    @Transactional
    public ProcessDTO createProcess(ProcessDTO dto) {
        OperatorContext operator = requireAdmin();
        String code = dto.code().trim();
        if (processInfoRepository.existsByCode(code)) {
            throw new ServiceException(String.format("工序编号【%s】已存在", code));
        }
        ProcessInfo entity = new ProcessInfo();
        entity.setCode(code);
        entity.setName(dto.name().trim());
        entity.setStatus(resolveStatus(dto.status(), AssetStatus.ENABLED));
        entity.setCreatedBy(operator.userId());
        entity.setCreatedTime(TimeUtil.now());
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        ProcessInfo saved = processInfoRepository.save(entity);
        recordAudit(saved.getCode(), "PROCESS_CREATE", null, saved.getStatus().name(), dto);
        return ProcessDTO.of(saved);
    }

    @Transactional
    public ProcessDTO updateProcess(ProcessDTO dto) {
        OperatorContext operator = requireAdmin();
        ProcessInfo entity = requireProcess(dto.id());
        String code = dto.code().trim();
        if (!entity.getCode().equals(code) && processInfoRepository.existsByCode(code)) {
            throw new ServiceException(String.format("工序编号【%s】已存在", code));
        }
        String previousState = entity.getStatus().name();
        entity.setCode(code);
        entity.setName(dto.name().trim());
        entity.setStatus(resolveStatus(dto.status(), entity.getStatus()));
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        ProcessInfo saved = processInfoRepository.save(entity);
        recordAudit(saved.getCode(), "PROCESS_UPDATE", previousState, saved.getStatus().name(), dto);
        return ProcessDTO.of(saved);
    }

    // ------------------------------------------------------------------
    // 故障分类
    // ------------------------------------------------------------------

    public List<FaultTypeDTO> listFaultTypes(String status) {
        currentOperatorService.current();
        AssetStatus assetStatus = parseStatus(status);
        List<FaultType> faultTypes = null == assetStatus
                ? faultTypeRepository.findAllByOrderByIdAsc()
                : faultTypeRepository.findByStatusOrderByIdAsc(assetStatus);
        return faultTypes.stream().map(FaultTypeDTO::of).toList();
    }

    @Transactional
    public FaultTypeDTO createFaultType(FaultTypeDTO dto) {
        OperatorContext operator = requireAdmin();
        String code = dto.code().trim();
        if (faultTypeRepository.existsByCode(code)) {
            throw new ServiceException(String.format("故障分类编号【%s】已存在", code));
        }
        FaultType entity = new FaultType();
        entity.setCode(code);
        entity.setName(dto.name().trim());
        entity.setStatus(resolveStatus(dto.status(), AssetStatus.ENABLED));
        entity.setCreatedBy(operator.userId());
        entity.setCreatedTime(TimeUtil.now());
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        FaultType saved = faultTypeRepository.save(entity);
        recordAudit(saved.getCode(), "FAULT_TYPE_CREATE", null, saved.getStatus().name(), dto);
        return FaultTypeDTO.of(saved);
    }

    @Transactional
    public FaultTypeDTO updateFaultType(FaultTypeDTO dto) {
        OperatorContext operator = requireAdmin();
        FaultType entity = requireFaultType(dto.id());
        String code = dto.code().trim();
        if (!entity.getCode().equals(code) && faultTypeRepository.existsByCode(code)) {
            throw new ServiceException(String.format("故障分类编号【%s】已存在", code));
        }
        String previousState = entity.getStatus().name();
        entity.setCode(code);
        entity.setName(dto.name().trim());
        entity.setStatus(resolveStatus(dto.status(), entity.getStatus()));
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        FaultType saved = faultTypeRepository.save(entity);
        recordAudit(saved.getCode(), "FAULT_TYPE_UPDATE", previousState, saved.getStatus().name(), dto);
        return FaultTypeDTO.of(saved);
    }

    // ------------------------------------------------------------------
    // 内部方法
    // ------------------------------------------------------------------

    private OperatorContext requireAdmin() {
        OperatorContext operator = currentOperatorService.current();
        if (!operator.isAdmin()) {
            throw new ForbiddenException("基础资料维护仅超级管理员可执行");
        }
        return operator;
    }

    private Product requireProduct(Long id) {
        if (null == id) {
            throw new ServiceException("产品标识不能为空");
        }
        return productRepository.findById(id).orElseThrow(() -> new ServiceException("产品不存在"));
    }

    private ProcessInfo requireProcess(Long id) {
        if (null == id) {
            throw new ServiceException("工序标识不能为空");
        }
        return processInfoRepository.findById(id).orElseThrow(() -> new ServiceException("工序不存在"));
    }

    private FaultType requireFaultType(Long id) {
        if (null == id) {
            throw new ServiceException("故障分类标识不能为空");
        }
        return faultTypeRepository.findById(id).orElseThrow(() -> new ServiceException("故障分类不存在"));
    }

    private Map<Long, List<Long>> loadProcessIds(List<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return productProcessRepository.findByProductIdInOrderByProductIdAscProcessIdAsc(productIds).stream()
                .collect(Collectors.groupingBy(ProductProcess::getProductId,
                        Collectors.mapping(ProductProcess::getProcessId, Collectors.toList())));
    }

    private List<Long> replaceProcesses(Long productId, List<Long> processIds, OperatorContext operator) {
        productProcessRepository.deleteByProductId(productId);
        if (null == processIds || processIds.isEmpty()) {
            return List.of();
        }
        Set<Long> distinct = new LinkedHashSet<>(processIds);
        List<ProcessInfo> processes = processInfoRepository.findAllById(distinct);
        if (processes.size() != distinct.size()) {
            throw new ServiceException("存在未知的工序标识");
        }
        List<ProductProcess> relations = new ArrayList<>();
        for (Long processId : distinct) {
            ProductProcess relation = new ProductProcess();
            relation.setProductId(productId);
            relation.setProcessId(processId);
            relation.setCreatedBy(operator.userId());
            relation.setCreatedTime(TimeUtil.now());
            relations.add(relation);
        }
        productProcessRepository.saveAll(relations);
        return List.copyOf(distinct);
    }

    private AssetStatus parseStatus(String status) {
        return StringUtils.hasText(status) ? AssetStatus.of(status) : null;
    }

    private AssetStatus resolveStatus(String status, AssetStatus current) {
        return StringUtils.hasText(status) ? AssetStatus.of(status) : current;
    }

    private void recordAudit(String businessNo, String action, String previousState, String nextState, Object detail) {
        auditService.record(AuditCommand.builder()
                .businessType(AuditBusinessType.ACCOUNT)
                .businessNo(businessNo)
                .action(action)
                .previousState(previousState)
                .nextState(nextState)
                .detail(JsonUtil.writeAsString(detail))
                .build());
    }
}
