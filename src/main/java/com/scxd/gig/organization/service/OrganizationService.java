package com.scxd.gig.organization.service;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.organization.dto.FactoryDTO;
import com.scxd.gig.organization.dto.FixtureAssetDTO;
import com.scxd.gig.organization.dto.MachineDTO;
import com.scxd.gig.organization.dto.ProductionLineDTO;
import com.scxd.gig.organization.dto.WorkshopDTO;
import com.scxd.gig.organization.entity.Factory;
import com.scxd.gig.organization.entity.FixtureAsset;
import com.scxd.gig.organization.entity.Machine;
import com.scxd.gig.organization.entity.ProductionLine;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.organization.repository.FactoryRepository;
import com.scxd.gig.organization.repository.FixtureAssetRepository;
import com.scxd.gig.organization.repository.MachineRepository;
import com.scxd.gig.organization.repository.ProductionLineRepository;
import com.scxd.gig.organization.repository.WorkshopRepository;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 组织与设备台账服务。
 *
 * <p>维护动作仅超级管理员可执行；查询按账号归属收窄：
 * 非超管只能看到本工厂、本车间的基础资料，避免跨车间派单与信息泄露。</p>
 *
 * <p>结构归属（工厂、车间）不允许在修改时变更：机台、检具一旦落到某个车间，
 * 变更归属会让历史单据的车间隔离口径失真，需要调整时停用后重新建档。</p>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrganizationService {

    private final FactoryRepository factoryRepository;

    private final WorkshopRepository workshopRepository;

    private final ProductionLineRepository productionLineRepository;

    private final MachineRepository machineRepository;

    private final FixtureAssetRepository fixtureAssetRepository;

    private final CurrentOperatorService currentOperatorService;

    private final AuditService auditService;

    // ------------------------------------------------------------------
    // 工厂
    // ------------------------------------------------------------------

    public List<FactoryDTO> listFactories(String status) {
        OperatorContext operator = currentOperatorService.current();
        AssetStatus assetStatus = parseStatus(status);
        List<Factory> factories;
        if (operator.isAdmin()) {
            factories = null == assetStatus
                    ? factoryRepository.findAllByOrderByIdAsc()
                    : factoryRepository.findByStatusOrderByIdAsc(assetStatus);
        } else {
            if (null == operator.factoryId()) {
                return List.of();
            }
            factories = factoryRepository.findById(operator.factoryId())
                    .filter(factory -> null == assetStatus || factory.getStatus() == assetStatus)
                    .map(List::of)
                    .orElse(List.of());
        }
        return factories.stream().map(FactoryDTO::of).toList();
    }

    @Transactional
    public FactoryDTO createFactory(FactoryDTO dto) {
        OperatorContext operator = requireAdmin();
        String code = dto.code().trim();
        if (factoryRepository.existsByCode(code)) {
            throw new ServiceException(String.format("工厂编号【%s】已存在", code));
        }
        Factory entity = new Factory();
        entity.setCode(code);
        entity.setName(dto.name().trim());
        entity.setStatus(resolveStatus(dto.status(), AssetStatus.ENABLED));
        entity.setCreatedBy(operator.userId());
        entity.setCreatedTime(TimeUtil.now());
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        Factory saved = factoryRepository.save(entity);
        recordAudit(saved.getCode(), "FACTORY_CREATE", null, saved.getStatus().name(), dto);
        return FactoryDTO.of(saved);
    }

    @Transactional
    public FactoryDTO updateFactory(FactoryDTO dto) {
        OperatorContext operator = requireAdmin();
        Factory entity = requireFactory(dto.id());
        String code = dto.code().trim();
        if (!entity.getCode().equals(code) && factoryRepository.existsByCode(code)) {
            throw new ServiceException(String.format("工厂编号【%s】已存在", code));
        }
        String previousState = entity.getStatus().name();
        entity.setCode(code);
        entity.setName(dto.name().trim());
        entity.setStatus(resolveStatus(dto.status(), entity.getStatus()));
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        Factory saved = factoryRepository.save(entity);
        recordAudit(saved.getCode(), "FACTORY_UPDATE", previousState, saved.getStatus().name(), dto);
        return FactoryDTO.of(saved);
    }

    // ------------------------------------------------------------------
    // 车间
    // ------------------------------------------------------------------

    public List<WorkshopDTO> listWorkshops(Long factoryId, String status) {
        OperatorContext operator = currentOperatorService.current();
        if (null == factoryId) {
            throw new ServiceException("工厂标识不能为空");
        }
        Long scopedFactoryId = requireFactoryScope(operator, factoryId);
        AssetStatus assetStatus = parseStatus(status);
        List<Workshop> workshops;
        if (!operator.isAdmin() && null != operator.workshopId()) {
            workshops = workshopRepository.findById(operator.workshopId())
                    .filter(workshop -> workshop.getFactoryId().equals(scopedFactoryId))
                    .filter(workshop -> null == assetStatus || workshop.getStatus() == assetStatus)
                    .map(List::of)
                    .orElse(List.of());
        } else {
            workshops = null == assetStatus
                    ? workshopRepository.findByFactoryIdOrderByIdAsc(scopedFactoryId)
                    : workshopRepository.findByFactoryIdAndStatusOrderByIdAsc(scopedFactoryId, assetStatus);
        }
        return workshops.stream().map(WorkshopDTO::of).toList();
    }

    @Transactional
    public WorkshopDTO createWorkshop(WorkshopDTO dto) {
        OperatorContext operator = requireAdmin();
        Factory factory = requireFactory(dto.factoryId());
        String code = dto.code().trim();
        if (workshopRepository.existsByFactoryIdAndCode(factory.getId(), code)) {
            throw new ServiceException(String.format("工厂【%s】下车间编号【%s】已存在", factory.getCode(), code));
        }
        Workshop entity = new Workshop();
        entity.setFactoryId(factory.getId());
        entity.setCode(code);
        entity.setName(dto.name().trim());
        entity.setStatus(resolveStatus(dto.status(), AssetStatus.ENABLED));
        entity.setCreatedBy(operator.userId());
        entity.setCreatedTime(TimeUtil.now());
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        Workshop saved = workshopRepository.save(entity);
        recordAudit(saved.getCode(), "WORKSHOP_CREATE", null, saved.getStatus().name(), dto);
        return WorkshopDTO.of(saved);
    }

    @Transactional
    public WorkshopDTO updateWorkshop(WorkshopDTO dto) {
        OperatorContext operator = requireAdmin();
        Workshop entity = requireWorkshop(dto.id());
        if (!entity.getFactoryId().equals(dto.factoryId())) {
            throw new ServiceException("不允许变更车间所属工厂，请停用后重新建档");
        }
        String code = dto.code().trim();
        if (!entity.getCode().equals(code) && workshopRepository.existsByFactoryIdAndCode(entity.getFactoryId(), code)) {
            throw new ServiceException(String.format("车间编号【%s】已存在", code));
        }
        String previousState = entity.getStatus().name();
        entity.setCode(code);
        entity.setName(dto.name().trim());
        entity.setStatus(resolveStatus(dto.status(), entity.getStatus()));
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        Workshop saved = workshopRepository.save(entity);
        recordAudit(saved.getCode(), "WORKSHOP_UPDATE", previousState, saved.getStatus().name(), dto);
        return WorkshopDTO.of(saved);
    }

    // ------------------------------------------------------------------
    // 产线
    // ------------------------------------------------------------------

    public List<ProductionLineDTO> listLines(Long workshopId, String status) {
        OperatorContext operator = currentOperatorService.current();
        Long scopedWorkshopId = requireWorkshopScope(operator, workshopId);
        AssetStatus assetStatus = parseStatus(status);
        List<ProductionLine> lines = null == assetStatus
                ? productionLineRepository.findByWorkshopIdOrderByIdAsc(scopedWorkshopId)
                : productionLineRepository.findByWorkshopIdAndStatusOrderByIdAsc(scopedWorkshopId, assetStatus);
        return lines.stream().map(ProductionLineDTO::of).toList();
    }

    @Transactional
    public ProductionLineDTO createLine(ProductionLineDTO dto) {
        OperatorContext operator = requireAdmin();
        Workshop workshop = requireWorkshop(dto.workshopId());
        requireSameFactory(workshop, dto.factoryId());
        String code = dto.code().trim();
        if (productionLineRepository.existsByWorkshopIdAndCode(workshop.getId(), code)) {
            throw new ServiceException(String.format("车间【%s】下产线编号【%s】已存在", workshop.getCode(), code));
        }
        ProductionLine entity = new ProductionLine();
        entity.setFactoryId(workshop.getFactoryId());
        entity.setWorkshopId(workshop.getId());
        entity.setCode(code);
        entity.setName(dto.name().trim());
        entity.setStatus(resolveStatus(dto.status(), AssetStatus.ENABLED));
        entity.setCreatedBy(operator.userId());
        entity.setCreatedTime(TimeUtil.now());
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        ProductionLine saved = productionLineRepository.save(entity);
        recordAudit(saved.getCode(), "LINE_CREATE", null, saved.getStatus().name(), dto);
        return ProductionLineDTO.of(saved);
    }

    @Transactional
    public ProductionLineDTO updateLine(ProductionLineDTO dto) {
        OperatorContext operator = requireAdmin();
        ProductionLine entity = requireLine(dto.id());
        if (!entity.getWorkshopId().equals(dto.workshopId()) || !entity.getFactoryId().equals(dto.factoryId())) {
            throw new ServiceException("不允许变更产线所属工厂或车间，请停用后重新建档");
        }
        String code = dto.code().trim();
        if (!entity.getCode().equals(code) && productionLineRepository.existsByWorkshopIdAndCode(entity.getWorkshopId(), code)) {
            throw new ServiceException(String.format("产线编号【%s】已存在", code));
        }
        String previousState = entity.getStatus().name();
        entity.setCode(code);
        entity.setName(dto.name().trim());
        entity.setStatus(resolveStatus(dto.status(), entity.getStatus()));
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        ProductionLine saved = productionLineRepository.save(entity);
        recordAudit(saved.getCode(), "LINE_UPDATE", previousState, saved.getStatus().name(), dto);
        return ProductionLineDTO.of(saved);
    }

    // ------------------------------------------------------------------
    // 机台
    // ------------------------------------------------------------------

    public List<MachineDTO> listMachines(Long workshopId, Long lineId, String status) {
        OperatorContext operator = currentOperatorService.current();
        Long scopedWorkshopId = requireWorkshopScope(operator, workshopId);
        AssetStatus assetStatus = parseStatus(status);
        List<Machine> machines;
        if (null != lineId) {
            machines = machineRepository.findByWorkshopIdAndLineIdOrderByIdAsc(scopedWorkshopId, lineId);
            if (null != assetStatus) {
                machines = machines.stream().filter(machine -> machine.getStatus() == assetStatus).toList();
            }
        } else {
            machines = null == assetStatus
                    ? machineRepository.findByWorkshopIdOrderByIdAsc(scopedWorkshopId)
                    : machineRepository.findByWorkshopIdAndStatusOrderByIdAsc(scopedWorkshopId, assetStatus);
        }
        return machines.stream().map(MachineDTO::of).toList();
    }

    @Transactional
    public MachineDTO createMachine(MachineDTO dto) {
        OperatorContext operator = requireAdmin();
        Workshop workshop = requireWorkshop(dto.workshopId());
        requireSameFactory(workshop, dto.factoryId());
        String code = dto.code().trim();
        if (machineRepository.existsByWorkshopIdAndCode(workshop.getId(), code)) {
            throw new ServiceException(String.format("车间【%s】下机台号【%s】已存在", workshop.getCode(), code));
        }
        Machine entity = new Machine();
        entity.setFactoryId(workshop.getFactoryId());
        entity.setWorkshopId(workshop.getId());
        entity.setLineId(requireLineInWorkshop(dto.lineId(), workshop.getId()));
        entity.setCode(code);
        entity.setName(trimToNull(dto.name()));
        entity.setStatus(resolveStatus(dto.status(), AssetStatus.ENABLED));
        entity.setCreatedBy(operator.userId());
        entity.setCreatedTime(TimeUtil.now());
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        Machine saved = machineRepository.save(entity);
        recordAudit(saved.getCode(), "MACHINE_CREATE", null, saved.getStatus().name(), dto);
        return MachineDTO.of(saved);
    }

    @Transactional
    public MachineDTO updateMachine(MachineDTO dto) {
        OperatorContext operator = requireAdmin();
        Machine entity = requireMachine(dto.id());
        if (!entity.getWorkshopId().equals(dto.workshopId()) || !entity.getFactoryId().equals(dto.factoryId())) {
            throw new ServiceException("不允许变更机台所属工厂或车间，请停用后重新建档");
        }
        String code = dto.code().trim();
        if (!entity.getCode().equals(code) && machineRepository.existsByWorkshopIdAndCode(entity.getWorkshopId(), code)) {
            throw new ServiceException(String.format("机台号【%s】已存在", code));
        }
        String previousState = entity.getStatus().name();
        entity.setCode(code);
        entity.setName(trimToNull(dto.name()));
        entity.setLineId(requireLineInWorkshop(dto.lineId(), entity.getWorkshopId()));
        entity.setStatus(resolveStatus(dto.status(), entity.getStatus()));
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        Machine saved = machineRepository.save(entity);
        recordAudit(saved.getCode(), "MACHINE_UPDATE", previousState, saved.getStatus().name(), dto);
        return MachineDTO.of(saved);
    }

    // ------------------------------------------------------------------
    // 检具
    // ------------------------------------------------------------------

    public List<FixtureAssetDTO> listFixtures(Long workshopId, String status) {
        OperatorContext operator = currentOperatorService.current();
        Long scopedWorkshopId = requireWorkshopScope(operator, workshopId);
        AssetStatus assetStatus = parseStatus(status);
        List<FixtureAsset> fixtures = null == assetStatus
                ? fixtureAssetRepository.findByWorkshopIdOrderByIdAsc(scopedWorkshopId)
                : fixtureAssetRepository.findByWorkshopIdAndStatusOrderByIdAsc(scopedWorkshopId, assetStatus);
        return fixtures.stream().map(FixtureAssetDTO::of).toList();
    }

    @Transactional
    public FixtureAssetDTO createFixture(FixtureAssetDTO dto) {
        OperatorContext operator = requireAdmin();
        Workshop workshop = requireWorkshop(dto.workshopId());
        requireSameFactory(workshop, dto.factoryId());
        String code = dto.code().trim();
        if (fixtureAssetRepository.existsByWorkshopIdAndCode(workshop.getId(), code)) {
            throw new ServiceException(String.format("车间【%s】下检具编号【%s】已存在", workshop.getCode(), code));
        }
        FixtureAsset entity = new FixtureAsset();
        entity.setFactoryId(workshop.getFactoryId());
        entity.setWorkshopId(workshop.getId());
        entity.setCode(code);
        entity.setName(dto.name().trim());
        entity.setStation(trimToNull(dto.station()));
        entity.setStatus(resolveStatus(dto.status(), AssetStatus.ENABLED));
        entity.setCreatedBy(operator.userId());
        entity.setCreatedTime(TimeUtil.now());
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        FixtureAsset saved = fixtureAssetRepository.save(entity);
        recordAudit(saved.getCode(), "FIXTURE_CREATE", null, saved.getStatus().name(), dto);
        return FixtureAssetDTO.of(saved);
    }

    @Transactional
    public FixtureAssetDTO updateFixture(FixtureAssetDTO dto) {
        OperatorContext operator = requireAdmin();
        FixtureAsset entity = requireFixture(dto.id());
        if (!entity.getWorkshopId().equals(dto.workshopId()) || !entity.getFactoryId().equals(dto.factoryId())) {
            throw new ServiceException("不允许变更检具所属工厂或车间，请停用后重新建档");
        }
        String code = dto.code().trim();
        if (!entity.getCode().equals(code) && fixtureAssetRepository.existsByWorkshopIdAndCode(entity.getWorkshopId(), code)) {
            throw new ServiceException(String.format("检具编号【%s】已存在", code));
        }
        String previousState = entity.getStatus().name();
        entity.setCode(code);
        entity.setName(dto.name().trim());
        entity.setStation(trimToNull(dto.station()));
        entity.setStatus(resolveStatus(dto.status(), entity.getStatus()));
        entity.setUpdatedBy(operator.userId());
        entity.setUpdatedTime(TimeUtil.now());
        FixtureAsset saved = fixtureAssetRepository.save(entity);
        recordAudit(saved.getCode(), "FIXTURE_UPDATE", previousState, saved.getStatus().name(), dto);
        return FixtureAssetDTO.of(saved);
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

    private Long requireFactoryScope(OperatorContext operator, Long factoryId) {
        if (operator.isAdmin()) {
            return factoryId;
        }
        if (null == operator.factoryId()) {
            throw new ForbiddenException("当前账号未归属工厂，无法查看基础资料");
        }
        if (!operator.factoryId().equals(factoryId)) {
            throw new ForbiddenException("无权查看其他工厂的基础资料");
        }
        return factoryId;
    }

    private Long requireWorkshopScope(OperatorContext operator, Long workshopId) {
        if (null == workshopId) {
            throw new ServiceException("车间标识不能为空");
        }
        if (operator.isAdmin()) {
            return workshopId;
        }
        if (null == operator.workshopId()) {
            throw new ForbiddenException("当前账号未归属车间，无法查看基础资料");
        }
        if (!operator.workshopId().equals(workshopId)) {
            throw new ForbiddenException("无权查看其他车间的基础资料");
        }
        return workshopId;
    }

    private Factory requireFactory(Long id) {
        if (null == id) {
            throw new ServiceException("工厂标识不能为空");
        }
        return factoryRepository.findById(id).orElseThrow(() -> new ServiceException("工厂不存在"));
    }

    private Workshop requireWorkshop(Long id) {
        if (null == id) {
            throw new ServiceException("车间标识不能为空");
        }
        return workshopRepository.findById(id).orElseThrow(() -> new ServiceException("车间不存在"));
    }

    private ProductionLine requireLine(Long id) {
        if (null == id) {
            throw new ServiceException("产线标识不能为空");
        }
        return productionLineRepository.findById(id).orElseThrow(() -> new ServiceException("产线不存在"));
    }

    private Machine requireMachine(Long id) {
        if (null == id) {
            throw new ServiceException("机台标识不能为空");
        }
        return machineRepository.findById(id).orElseThrow(() -> new ServiceException("机台不存在"));
    }

    private FixtureAsset requireFixture(Long id) {
        if (null == id) {
            throw new ServiceException("检具标识不能为空");
        }
        return fixtureAssetRepository.findById(id).orElseThrow(() -> new ServiceException("检具不存在"));
    }

    private void requireSameFactory(Workshop workshop, Long factoryId) {
        if (null == factoryId || !workshop.getFactoryId().equals(factoryId)) {
            throw new ServiceException("车间与工厂归属不一致");
        }
    }

    private Long requireLineInWorkshop(Long lineId, Long workshopId) {
        if (null == lineId) {
            return null;
        }
        ProductionLine line = requireLine(lineId);
        if (!line.getWorkshopId().equals(workshopId)) {
            throw new ServiceException("产线不属于该车间");
        }
        return line.getId();
    }

    private AssetStatus parseStatus(String status) {
        return StringUtils.hasText(status) ? AssetStatus.of(status) : null;
    }

    private AssetStatus resolveStatus(String status, AssetStatus current) {
        return StringUtils.hasText(status) ? AssetStatus.of(status) : current;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private void recordAudit(String businessNo, String action,
                             String previousState, String nextState, Object detail) {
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
