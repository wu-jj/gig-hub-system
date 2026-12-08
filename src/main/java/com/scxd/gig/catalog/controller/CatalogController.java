package com.scxd.gig.catalog.controller;

import com.scxd.gig.application.response.Response;
import com.scxd.gig.catalog.dto.FaultTypeDTO;
import com.scxd.gig.catalog.dto.ProcessDTO;
import com.scxd.gig.catalog.dto.ProductDTO;
import com.scxd.gig.catalog.service.CatalogService;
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
 * 产品、工序与故障分类字典接口。
 * 全厂共用，不做车间隔离；维护动作仅超级管理员可用（URI 权限 100026-100028）。
 */
@Tag(name = "基础资料-产品与字典", description = "调试产品、工序、故障分类")
@RestController
@RequiredArgsConstructor
public class CatalogController {

    private final CatalogService catalogService;

    // ------------------------------------------------------------------
    // 产品
    // ------------------------------------------------------------------

    @Operation(summary = "查询产品列表", description = "返回产品及其可用工序")
    @GetMapping("/product")
    public Response<List<ProductDTO>> listProducts(@RequestParam(required = false) String status) {
        return Response.success(catalogService.listProducts(status));
    }

    @Operation(summary = "新增产品")
    @PostMapping("/product")
    public Response<ProductDTO> createProduct(@Valid @RequestBody ProductDTO dto) {
        return Response.success(catalogService.createProduct(dto));
    }

    @Operation(summary = "修改产品", description = "processIds 传 null 保持原关联，传空集合清空关联")
    @PutMapping("/product")
    public Response<ProductDTO> updateProduct(@Valid @RequestBody ProductDTO dto) {
        return Response.success(catalogService.updateProduct(dto));
    }

    // ------------------------------------------------------------------
    // 工序
    // ------------------------------------------------------------------

    @Operation(summary = "查询工序列表")
    @GetMapping("/process")
    public Response<List<ProcessDTO>> listProcesses(@RequestParam(required = false) String status) {
        return Response.success(catalogService.listProcesses(status));
    }

    @Operation(summary = "新增工序")
    @PostMapping("/process")
    public Response<ProcessDTO> createProcess(@Valid @RequestBody ProcessDTO dto) {
        return Response.success(catalogService.createProcess(dto));
    }

    @Operation(summary = "修改工序")
    @PutMapping("/process")
    public Response<ProcessDTO> updateProcess(@Valid @RequestBody ProcessDTO dto) {
        return Response.success(catalogService.updateProcess(dto));
    }

    // ------------------------------------------------------------------
    // 故障分类
    // ------------------------------------------------------------------

    @Operation(summary = "查询故障分类列表")
    @GetMapping("/fault-type")
    public Response<List<FaultTypeDTO>> listFaultTypes(@RequestParam(required = false) String status) {
        return Response.success(catalogService.listFaultTypes(status));
    }

    @Operation(summary = "新增故障分类")
    @PostMapping("/fault-type")
    public Response<FaultTypeDTO> createFaultType(@Valid @RequestBody FaultTypeDTO dto) {
        return Response.success(catalogService.createFaultType(dto));
    }

    @Operation(summary = "修改故障分类")
    @PutMapping("/fault-type")
    public Response<FaultTypeDTO> updateFaultType(@Valid @RequestBody FaultTypeDTO dto) {
        return Response.success(catalogService.updateFaultType(dto));
    }
}
