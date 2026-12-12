package com.scxd.gig.app.data.repository

import com.scxd.gig.app.core.network.ApiClient
import com.scxd.gig.app.core.network.apiData
import com.scxd.gig.app.data.model.FaultTypeDto
import com.scxd.gig.app.data.model.FixtureAssetDto
import com.scxd.gig.app.data.model.MachineDto
import com.scxd.gig.app.data.model.OrganizationNameDto
import com.scxd.gig.app.data.model.ProcessDto
import com.scxd.gig.app.data.model.ProductDto

/**
 * 基础资料只读。
 * 派单与报修只选启用资料。按产线查历史单据时也允许选择停用产线。
 */
class CatalogRepository(private val apiClient: ApiClient) {

    private val service get() = apiClient.service

    suspend fun factories(): Result<List<OrganizationNameDto>> =
        apiData { service.factories() }

    suspend fun workshops(factoryId: Long): Result<List<OrganizationNameDto>> =
        apiData { service.workshops(factoryId) }

    suspend fun lines(workshopId: Long): Result<List<OrganizationNameDto>> = apiData { service.lines(workshopId) }

    suspend fun machines(workshopId: Long): Result<List<MachineDto>> =
        apiData { service.machines(workshopId = workshopId, status = ENABLED) }

    suspend fun fixtures(workshopId: Long): Result<List<FixtureAssetDto>> =
        apiData { service.fixtures(workshopId = workshopId, status = ENABLED) }

    suspend fun products(): Result<List<ProductDto>> = apiData { service.products(status = ENABLED) }

    suspend fun processes(): Result<List<ProcessDto>> = apiData { service.processes(status = ENABLED) }

    suspend fun faultTypes(): Result<List<FaultTypeDto>> = apiData { service.faultTypes(status = ENABLED) }

    private companion object {
        const val ENABLED = "ENABLED"
    }
}
