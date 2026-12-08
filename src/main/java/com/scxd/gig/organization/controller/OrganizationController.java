package com.scxd.gig.organization.controller;

import com.scxd.gig.application.response.Response;
import com.scxd.gig.organization.dto.FactoryDTO;
import com.scxd.gig.organization.dto.FixtureAssetDTO;
import com.scxd.gig.organization.dto.MachineDTO;
import com.scxd.gig.organization.dto.ProductionLineDTO;
import com.scxd.gig.organization.dto.WorkshopDTO;
import com.scxd.gig.organization.service.OrganizationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 组织与设备台账接口。
 * 查询按账号归属收窄；维护动作仅超级管理员可用（URI 权限 100021-100025）。
 */
@Tag(name = "基础资料-组织与设备", description = "工厂、车间、产线、机台、检具台账")
@RestController
@RequiredArgsConstructor
public class OrganizationController {

    private final OrganizationService organizationService;

    // ------------------------------------------------------------------
    // 工厂
    // ------------------------------------------------------------------

    @Operation(summary = "查询工厂列表", description = "非超管只能看到所属工厂")
    @GetMapping("/factory")
    public Response<List<FactoryDTO>> listFactories(@RequestParam(required = false) String status) {
        return Response.success(organizationService.listFactories(status));
    }

    @Operation(summary = "新增工厂")
    @PostMapping("/factory")
    public Response<FactoryDTO> createFactory(@Valid @RequestBody FactoryDTO dto) {
        return Response.success(organizationService.createFactory(dto));
    }

    @Operation(summary = "修改工厂")
    @PutMapping("/factory")
    public Response<FactoryDTO> updateFactory(@Valid @RequestBody FactoryDTO dto) {
        return Response.success(organizationService.updateFactory(dto));
    }

    // ------------------------------------------------------------------
    // 车间
    // ------------------------------------------------------------------

    @Operation(summary = "查询车间列表", description = "按工厂查询；非超管只能看到所属车间")
    @GetMapping("/workshop")
    public Response<List<WorkshopDTO>> listWorkshops(@RequestParam Long factoryId,
                                                     @RequestParam(required = false) String status) {
        return Response.success(organizationService.listWorkshops(factoryId, status));
    }

    @Operation(summary = "新增车间")
    @PostMapping("/workshop")
    public Response<WorkshopDTO> createWorkshop(@Valid @RequestBody WorkshopDTO dto) {
        return Response.success(organizationService.createWorkshop(dto));
    }

    @Operation(summary = "修改车间", description = "不允许变更所属工厂")
    @PutMapping("/workshop")
    public Response<WorkshopDTO> updateWorkshop(@Valid @RequestBody WorkshopDTO dto) {
        return Response.success(organizationService.updateWorkshop(dto));
    }

    // ------------------------------------------------------------------
    // 产线
    // ------------------------------------------------------------------

    @Operation(summary = "查询产线列表", description = "按车间查询")
    @GetMapping("/line")
    public Response<List<ProductionLineDTO>> listLines(@RequestParam Long workshopId,
                                                       @RequestParam(required = false) String status) {
        return Response.success(organizationService.listLines(workshopId, status));
    }

    @Operation(summary = "新增产线")
    @PostMapping("/line")
    public Response<ProductionLineDTO> createLine(@Valid @RequestBody ProductionLineDTO dto) {
        return Response.success(organizationService.createLine(dto));
    }

    @Operation(summary = "修改产线", description = "不允许变更所属工厂或车间")
    @PutMapping("/line")
    public Response<ProductionLineDTO> updateLine(@Valid @RequestBody ProductionLineDTO dto) {
        return Response.success(organizationService.updateLine(dto));
    }

    // ------------------------------------------------------------------
    // 机台
    // ------------------------------------------------------------------

    @Operation(summary = "查询机台列表", description = "按车间查询，可按产线过滤")
    @GetMapping("/machine")
    public Response<List<MachineDTO>> listMachines(@RequestParam Long workshopId,
                                                   @RequestParam(required = false) Long lineId,
                                                   @RequestParam(required = false) String status) {
        return Response.success(organizationService.listMachines(workshopId, lineId, status));
    }

    @Operation(summary = "新增机台")
    @PostMapping("/machine")
    public Response<MachineDTO> createMachine(@Valid @RequestBody MachineDTO dto) {
        return Response.success(organizationService.createMachine(dto));
    }

    @Operation(summary = "修改机台", description = "不允许变更所属工厂或车间；机台号变更不影响历史单据快照")
    @PutMapping("/machine")
    public Response<MachineDTO> updateMachine(@Valid @RequestBody MachineDTO dto) {
        return Response.success(organizationService.updateMachine(dto));
    }

    // ------------------------------------------------------------------
    // 检具
    // ------------------------------------------------------------------

    @Operation(summary = "查询检具列表", description = "按车间查询")
    @GetMapping("/fixture")
    public Response<List<FixtureAssetDTO>> listFixtures(@RequestParam Long workshopId,
                                                        @RequestParam(required = false) String status) {
        return Response.success(organizationService.listFixtures(workshopId, status));
    }

    @Operation(summary = "新增检具")
    @PostMapping("/fixture")
    public Response<FixtureAssetDTO> createFixture(@Valid @RequestBody FixtureAssetDTO dto) {
        return Response.success(organizationService.createFixture(dto));
    }

    @Operation(summary = "修改检具", description = "不允许变更所属工厂或车间")
    @PutMapping("/fixture")
    public Response<FixtureAssetDTO> updateFixture(@Valid @RequestBody FixtureAssetDTO dto) {
        return Response.success(organizationService.updateFixture(dto));
    }
}
