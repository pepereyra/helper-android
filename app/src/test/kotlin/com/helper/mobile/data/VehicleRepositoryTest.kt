package com.helper.mobile.data

import com.helper.mobile.data.local.VehicleDao
import com.helper.mobile.data.local.VehicleEntity
import com.helper.mobile.data.remote.HelperApi
import com.helper.mobile.data.remote.VehicleResponse
import com.helper.mobile.data.repository.VehicleRepositoryImpl
import com.helper.mobile.domain.repository.RemoteActionResult
import com.helper.mobile.ui.ApprovedMechanicSession
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response
import java.io.IOException

/** Los vehículos que la cuenta ya tiene en el servidor se traen al teléfono (por ejemplo, después de entrar). */
class VehicleRepositoryTest {

    private class MemoryVehicleDao : VehicleDao {
        val rows = MutableStateFlow<Map<String, VehicleEntity>>(emptyMap())
        override fun observeAll(): Flow<List<VehicleEntity>> = rows.map { it.values.toList() }
        override suspend fun find(id: String) = rows.value[id]
        override suspend fun findByRemoteId(remoteId: String) = rows.value.values.firstOrNull { it.remoteId == remoteId }
        override suspend fun upsert(vehicle: VehicleEntity) {
            rows.value = rows.value + (vehicle.id to vehicle)
        }
    }

    private val dao = MemoryVehicleDao()
    private val api = mockk<HelperApi>()
    private val repository = VehicleRepositoryImpl(dao, api, ApprovedMechanicSession())

    @Test
    fun aVehicleThatOnlyTheServerHasShowsUpInThePhone() = runTest {
        coEvery { api.vehicles(any()) } returns
            Response.success(listOf(VehicleResponse("s-1", "BICYCLE", "Trek", "FX 2", "Negra", null)))

        assertEquals(RemoteActionResult.Done, repository.refresh())

        val saved = dao.rows.value.values.single()
        assertEquals("s-1", saved.remoteId)
        assertEquals("Trek", saved.brand)
    }

    @Test
    fun aKnownVehicleIsUpdatedWithoutDuplicatingIt() = runTest {
        dao.upsert(VehicleEntity("local-1", "s-1", "BICYCLE", "Trek", "FX", null, null))
        coEvery { api.vehicles(any()) } returns
            Response.success(listOf(VehicleResponse("s-1", "BICYCLE", "Trek", "FX 2", "Negra", null)))

        repository.refresh()

        val saved = dao.rows.value.values.single()
        assertEquals("local-1", saved.id)
        assertEquals("FX 2", saved.model)
    }

    @Test
    fun withoutConnectionTheSavedOnesStay() = runTest {
        dao.upsert(VehicleEntity("local-1", null, "MOTORCYCLE", "Honda", "Wave", null, "AB123CD"))
        coEvery { api.vehicles(any()) } throws IOException("sin red")

        assertEquals(RemoteActionResult.NoConnection, repository.refresh())
        assertEquals(1, dao.rows.value.size)
    }
}
