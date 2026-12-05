package com.eventtix.app.fragment

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.eventtix.app.databinding.FragmentAdminAnalyticsBinding
import com.eventtix.app.model.Event
import com.eventtix.app.model.Order
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import com.github.mikephil.charting.formatter.PercentFormatter
import com.github.mikephil.charting.formatter.ValueFormatter
import com.google.android.material.color.MaterialColors
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.util.Locale

class AdminAnalyticsFragment : Fragment() {

    private var _binding: FragmentAdminAnalyticsBinding? = null
    private val binding get() = _binding!!

    private lateinit var db: FirebaseFirestore
    private var ordersListener: ListenerRegistration? = null
    private var eventsListener: ListenerRegistration? = null

    private var cachedOrders: List<Order> = emptyList()
    private var cachedEvents: List<Event> = emptyList()

    private val turkishLocale: Locale = Locale.forLanguageTag("tr-TR")
    private val categoriesOrder = listOf("Konser", "Seminer", "Turnuva", "Atölye")
    private val chartColors = listOf(
        Color.parseColor("#F5B400"),
        Color.parseColor("#00897B"),
        Color.parseColor("#E65100"),
        Color.parseColor("#E53935"),
        Color.parseColor("#1E88E5")
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAdminAnalyticsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        db = FirebaseFirestore.getInstance()

        configureChartAppearances()
        observeAnalyticsData()
    }

    private fun resolveOnSurfaceColor(): Int {
        return MaterialColors.getColor(
            requireContext(),
            com.google.android.material.R.attr.colorOnSurface,
            Color.GRAY
        )
    }

    private fun resolveSurfaceColor(): Int {
        return MaterialColors.getColor(
            requireContext(),
            com.google.android.material.R.attr.colorSurface,
            Color.WHITE
        )
    }

    private fun configureChartAppearances() {
        val textColor = resolveOnSurfaceColor()
        val holeColor = resolveSurfaceColor()

        binding.pieChartRevenue.apply {
            description.isEnabled = false
            isDrawHoleEnabled = true
            setHoleColor(holeColor)
            holeRadius = 48f
            transparentCircleRadius = 54f
            setUsePercentValues(true)
            setEntryLabelColor(Color.WHITE)
            setEntryLabelTextSize(11f)
            setCenterTextColor(textColor)
            setCenterTextSize(13f)
            setNoDataText("Henüz satış verisi bulunmuyor")
            setNoDataTextColor(textColor)
            legend.textColor = textColor
            legend.textSize = 12f
            legend.isWordWrapEnabled = true
        }

        binding.barChartTickets.apply {
            description.isEnabled = false
            setDrawGridBackground(false)
            setFitBars(true)
            setPinchZoom(false)
            setScaleEnabled(false)
            setNoDataText("Henüz bilet satışı bulunmuyor")
            setNoDataTextColor(textColor)
            legend.isEnabled = false

            xAxis.apply {
                position = XAxis.XAxisPosition.BOTTOM
                setDrawGridLines(false)
                granularity = 1f
                this.textColor = textColor
                textSize = 12f
            }

            axisLeft.apply {
                axisMinimum = 0f
                granularity = 1f
                this.textColor = textColor
                textSize = 11f
            }
            axisRight.isEnabled = false
        }
    }

    private fun observeAnalyticsData() {
        binding.progressBarAnalytics.visibility = View.VISIBLE

        eventsListener?.remove()
        eventsListener = db.collection("events")
            .addSnapshotListener { snapshots, _ ->
                if (!isAdded || _binding == null) return@addSnapshotListener
                cachedEvents = snapshots?.documents
                    ?.mapNotNull { doc ->
                        doc.toObject(Event::class.java)?.apply {
                            if (eventId.isBlank()) eventId = doc.id
                        }
                    }
                    ?: emptyList()
                renderAnalytics()
            }

        ordersListener?.remove()
        ordersListener = db.collection("orders")
            .addSnapshotListener { snapshots, _ ->
                if (!isAdded || _binding == null) return@addSnapshotListener
                binding.progressBarAnalytics.visibility = View.GONE
                cachedOrders = snapshots?.documents
                    ?.mapNotNull { doc ->
                        doc.toObject(Order::class.java)?.apply {
                            if (orderId.isBlank()) orderId = doc.id
                        }
                    }
                    ?: emptyList()
                renderAnalytics()
            }
    }

    private fun renderAnalytics() {
        if (_binding == null) return

        val eventCategoryById = cachedEvents.associate { it.eventId to it.category }

        val activeOrders = cachedOrders.filterNot { it.status.equals("İptal Edildi", ignoreCase = true) }

        val totalRevenue = activeOrders.sumOf { it.totalAmount }
        val approvedRevenue = activeOrders
            .filter { it.status.equals("Onaylandı", ignoreCase = true) }
            .sumOf { it.totalAmount }
        val pendingCount = activeOrders.count { !it.status.equals("Onaylandı", ignoreCase = true) }

        var totalTicketsSold = 0
        var studentSold = 0
        var standardSold = 0
        var vipSold = 0

        val revenueByCategory = linkedMapOf<String, Double>()
        val ticketsByCategory = linkedMapOf<String, Int>()
        categoriesOrder.forEach { cat ->
            revenueByCategory[cat] = 0.0
            ticketsByCategory[cat] = 0
        }

        for (order in activeOrders) {
            for (item in order.items) {
                totalTicketsSold += item.quantity
                when (item.tier) {
                    Event.TIER_STUDENT -> studentSold += item.quantity
                    Event.TIER_VIP -> vipSold += item.quantity
                    else -> standardSold += item.quantity
                }

                val category = item.category.ifBlank {
                    eventCategoryById[item.eventId].orEmpty().ifBlank { "Diğer" }
                }
                revenueByCategory[category] =
                    (revenueByCategory[category] ?: 0.0) + (item.unitPrice * item.quantity)
                ticketsByCategory[category] =
                    (ticketsByCategory[category] ?: 0) + item.quantity
            }
        }

        // KPI Kartlarını Güncelle
        binding.tvTotalRevenue.text = String.format(turkishLocale, "%.2f ₺", totalRevenue)
        binding.tvApprovedRevenue.text = String.format(turkishLocale, "Onaylı: %.2f ₺", approvedRevenue)
        binding.tvTotalTicketsSold.text = "$totalTicketsSold Adet"
        binding.tvTotalOrders.text = "${activeOrders.size} Sipariş ($pendingCount Beklemede)"
        binding.tvTierBreakdown.text =
            "Öğrenci: $studentSold bilet • Standart: $standardSold bilet • VIP: $vipSold bilet"

        val activeEventCount = cachedEvents.count { it.available }
        val remainingStock = cachedEvents.filter { it.available }.sumOf { it.totalEffectiveStock() }
        binding.tvInventorySummary.text =
            "Aktif Etkinlik: $activeEventCount / ${cachedEvents.size} • Kalan Kontenjan: $remainingStock"

        updatePieChart(revenueByCategory, totalRevenue)
        updateBarChart(ticketsByCategory)
    }

    private fun updatePieChart(revenueByCategory: Map<String, Double>, totalRevenue: Double) {
        val entries = revenueByCategory
            .filter { it.value > 0.0 }
            .map { (category, revenue) -> PieEntry(revenue.toFloat(), category) }

        if (entries.isEmpty()) {
            binding.pieChartRevenue.clear()
            binding.pieChartRevenue.invalidate()
            return
        }

        val dataSet = PieDataSet(entries, "").apply {
            colors = chartColors
            sliceSpace = 2.5f
            valueTextColor = Color.WHITE
            valueTextSize = 12f
        }

        val pieData = PieData(dataSet).apply {
            setValueFormatter(PercentFormatter(binding.pieChartRevenue))
        }

        binding.pieChartRevenue.apply {
            data = pieData
            centerText = String.format(turkishLocale, "Toplam\n%.0f ₺", totalRevenue)
            animateY(700)
            invalidate()
        }
    }

    private fun updateBarChart(ticketsByCategory: Map<String, Int>) {
        val textColor = resolveOnSurfaceColor()
        val labels = ticketsByCategory.keys.toList()
        val entries = labels.mapIndexed { index, category ->
            BarEntry(index.toFloat(), (ticketsByCategory[category] ?: 0).toFloat())
        }

        val hasAnySales = entries.any { it.y > 0f }
        if (!hasAnySales) {
            binding.barChartTickets.clear()
            binding.barChartTickets.invalidate()
            return
        }

        val dataSet = BarDataSet(entries, "Satılan Bilet").apply {
            colors = chartColors
            valueTextColor = textColor
            valueTextSize = 12f
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String {
                    return value.toInt().toString()
                }
            }
        }

        binding.barChartTickets.apply {
            xAxis.valueFormatter = IndexAxisValueFormatter(labels)
            xAxis.labelCount = labels.size
            data = BarData(dataSet).apply {
                barWidth = 0.55f
            }
            animateY(700)
            invalidate()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        ordersListener?.remove()
        ordersListener = null
        eventsListener?.remove()
        eventsListener = null
        _binding = null
    }
}
