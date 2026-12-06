package com.lifora.feature.pricebook

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.records.PriceBookRepository
import com.lifora.core.data.records.PurchaseInput
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.model.records.PlaceData
import com.lifora.core.model.records.PriceData
import com.lifora.core.model.records.ProductData
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.ShoppingData
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One price observation with its details decoded. */
data class Obs(val record: Record, val data: PriceData) {
    val at: Long get() = record.startAt ?: record.createdAt
    val unitPrice: Long get() = data.unitPriceMinor ?: (record.amountMinor ?: 0)
}

@HiltViewModel
class PriceBookViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val records: RecordRepository,
    private val pricebook: PriceBookRepository,
    finance: FinanceRepository,
) : ViewModel() {
    val productId: String = savedState.get<String>("id").orEmpty()
    val products: StateFlow<List<Record>> = records.observeKind(RecordKind.PRODUCT).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val places: StateFlow<List<Record>> = records.observeKind(RecordKind.PLACE).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val prices: StateFlow<List<Record>> = records.observeKind(RecordKind.PRICE).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val shopping: StateFlow<List<Record>> = records.observeKind(RecordKind.SHOPPING).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())

    /** Every price seen, for trends and "buy again". */
    fun points(): List<com.lifora.core.model.records.PricePoint> = prices.value.mapNotNull { r ->
        val d = runCatching { r.typed<PriceData>() }.getOrNull() ?: return@mapNotNull null
        val pid = r.parentId ?: return@mapNotNull null
        com.lifora.core.model.records.PricePoint(pid, d.placeId, d.unitPriceMinor ?: (r.amountMinor ?: 0), r.startAt ?: r.createdAt, d.purchased)
    }

    fun observations(productId: String): List<Obs> = prices.value.filter { it.parentId == productId }
        .map { Obs(it, runCatching { it.typed<PriceData>() }.getOrDefault(PriceData())) }
        .sortedByDescending { it.at }

    fun savePlace(id: String, name: String, data: PlaceData) = viewModelScope.launch {
        val old = if (id.isEmpty()) null else records.get(id)
        records.save((old ?: Record("", RecordKind.PLACE)).copy(title = name.trim()).withData(PlaceData.serializer(), data))
    }

    suspend fun addPlace(name: String, data: PlaceData): String = records.save(Record("", RecordKind.PLACE, title = name.trim()).withData(PlaceData.serializer(), data))

    fun recordPrice(input: PurchaseInput) = viewModelScope.launch { pricebook.recordPrice(input) }

    /** A new product with just a name (details can be added later). Returns its id. */
    suspend fun createProduct(name: String): String = records.save(Record("", RecordKind.PRODUCT, title = name.trim().take(200)))

    fun deletePrice(id: String) = viewModelScope.launch { records.moveToTrash(id) }

    fun addToList(title: String, productId: String?) = viewModelScope.launch {
        if (title.isNotBlank()) records.save(Record("", RecordKind.SHOPPING, title = title.trim()).withData(ShoppingData.serializer(), ShoppingData(productId)))
    }

    fun toggleItem(item: Record) = viewModelScope.launch {
        val d = runCatching { item.typed<ShoppingData>() }.getOrDefault(ShoppingData())
        records.save(item.withData(ShoppingData.serializer(), d.copy(checked = !d.checked)))
    }

    fun clearChecked() = viewModelScope.launch {
        shopping.value.filter { runCatching { it.typed<ShoppingData>().checked }.getOrDefault(false) }.forEach { records.moveToTrash(it.id) }
    }

    fun productData(r: Record) = runCatching { r.typed<ProductData>() }.getOrDefault(ProductData())
    fun placeData(r: Record) = runCatching { r.typed<PlaceData>() }.getOrDefault(PlaceData())
}
