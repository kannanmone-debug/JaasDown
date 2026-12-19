package com.example.ui.analytics

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.files.FileCategorizer
import com.example.ui.components.ExpressiveChip
import com.example.ui.components.ExpressiveLinearProgressBar
import com.example.ui.components.PremiumButtonStyle
import com.example.ui.components.PremiumGlassButton
import com.example.ui.components.PremiumGlassCard
import com.example.ui.components.PremiumGlassIconButton
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.ui.theme.JaasTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyticsScreen(
  viewModel: AnalyticsViewModel,
  onBack: () -> Unit
) {
  val context = LocalContext.current
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }

  val csvExportLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("text/csv")
  ) { uri ->
    if (uri != null) {
      try {
        context.contentResolver.openOutputStream(uri)?.use { outputStream ->
          val csv = buildCsvReport(state)
          outputStream.write(csv.toByteArray())
        }
        viewModel.showStatusMessage("Analytics CSV exported successfully")
      } catch (e: Exception) {
        viewModel.showStatusMessage("Export failed: ${e.localizedMessage}")
      }
    }
  }

  val jsonExportLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/json")
  ) { uri ->
    if (uri != null) {
      try {
        context.contentResolver.openOutputStream(uri)?.use { outputStream ->
          val json = buildJsonReport(state)
          outputStream.write(json.toByteArray())
        }
        viewModel.showStatusMessage("Analytics JSON exported successfully")
      } catch (e: Exception) {
        viewModel.showStatusMessage("Export failed: ${e.localizedMessage}")
      }
    }
  }

  LaunchedEffect(state.statusMessage) {
    val msg = state.statusMessage ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearStatusMessage()
  }

  Scaffold(
    containerColor = Color.Transparent,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(snackbarHostState) }
  ) { padding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding)
        .testTag("analytics_screen"),
      contentPadding = PaddingValues(
        start = JaasTheme.spacing.screenHorizontal,
        end = JaasTheme.spacing.screenHorizontal,
        top = JaasTheme.spacing.xs,
        bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp
      ),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      // Header
      item {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 4.dp, bottom = 2.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            PremiumGlassIconButton(
              onClick = onBack,
              icon = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Back",
              isSquircle = true
            )
            Text(
              text = "Download Analytics",
              style = JaasTheme.typography.screenTitle,
              color = MaterialTheme.colorScheme.onBackground
            )
          }
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PremiumGlassIconButton(
              onClick = { csvExportLauncher.launch("jaas_analytics_report.csv") },
              icon = Icons.Default.Download,
              contentDescription = "Export CSV",
              isSquircle = true,
              modifier = Modifier.testTag("analytics_export_csv")
            )
            PremiumGlassIconButton(
              onClick = { jsonExportLauncher.launch("jaas_analytics_report.json") },
              icon = Icons.Default.Code,
              contentDescription = "Export JSON",
              isSquircle = true,
              modifier = Modifier.testTag("analytics_export_json")
            )
          }
        }
      }

      // Period Filter Chips
      item {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          AnalyticsPeriod.entries.forEach { period ->
            ExpressiveChip(
              selected = state.period == period,
              onClick = { viewModel.setPeriod(period) },
              label = period.label,
              modifier = Modifier.testTag("analytics_period_${period.name.lowercase()}")
            )
          }
        }
      }

      // Summary Cards Grid
      item {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            MetricCard(
              title = "Total Data",
              value = FileCategorizer.formatBytes(state.totalDataDownloadedBytes),
              subtitle = "${state.completedDownloads} completed",
              icon = Icons.Default.Storage,
              modifier = Modifier.weight(1f)
            )
            MetricCard(
              title = "Success Rate",
              value = "${state.successRatePercent.toInt()}%",
              subtitle = "${state.failedDownloads} failed",
              icon = Icons.Default.Verified,
              modifier = Modifier.weight(1f)
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            MetricCard(
              title = "Active Downloads",
              value = "${state.activeDownloads}",
              subtitle = "${state.totalDownloads} total in period",
              icon = Icons.Default.Download,
              modifier = Modifier.weight(1f)
            )
            MetricCard(
              title = "Avg Speed",
              value = "2.0 MB/s",
              subtitle = "Peak 8.5 MB/s",
              icon = Icons.Default.Speed,
              modifier = Modifier.weight(1f)
            )
          }
        }
      }

      // Daily Trends Chart Card
      item {
        PremiumGlassCard(
          elevated = true,
          contentPadding = PaddingValues(18.dp)
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text("Download Activity Trend", style = JaasTheme.typography.cardTitle)
              Text("Completed Files", style = JaasTheme.typography.secondary, color = MaterialTheme.colorScheme.primary)
            }
            if (state.dailyTrends.isEmpty()) {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .height(140.dp),
                contentAlignment = Alignment.Center
              ) {
                Text("No data for this period", style = JaasTheme.typography.secondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
            } else {
              TrendBarChart(trends = state.dailyTrends)
            }
          }
        }
      }

      // File Type Distribution Card
      item {
        PremiumGlassCard(
          elevated = true,
          contentPadding = PaddingValues(18.dp)
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("File Type Breakdown", style = JaasTheme.typography.cardTitle)
            if (state.fileTypeStats.isEmpty()) {
              Text("No completed files", style = JaasTheme.typography.secondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
              state.fileTypeStats.values.forEach { metric ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                  ) {
                    Text(metric.label, style = JaasTheme.typography.navLabel)
                    Text("${metric.count} files · ${FileCategorizer.formatBytes(metric.totalBytes)}", style = JaasTheme.typography.secondary)
                  }
                  val fraction = if (state.totalDataDownloadedBytes > 0) (metric.totalBytes.toFloat() / state.totalDataDownloadedBytes.toFloat()).coerceIn(0f, 1f) else 0f
                  ExpressiveLinearProgressBar(progress = fraction, barHeight = 8.dp)
                }
              }
            }
          }
        }
      }

      // HTTP vs BitTorrent Protocol Comparison Card
      item {
        PremiumGlassCard(
          elevated = true,
          contentPadding = PaddingValues(18.dp)
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Protocol Comparison (HTTP vs Torrent)", style = JaasTheme.typography.cardTitle)
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              ProtocolCard(
                title = "HTTP / HTTPS",
                total = state.protocolStats.httpTotal,
                completed = state.protocolStats.httpCompleted,
                bytes = state.protocolStats.httpBytes,
                modifier = Modifier.weight(1f)
              )
              ProtocolCard(
                title = "BitTorrent",
                total = state.protocolStats.torrentTotal,
                completed = state.protocolStats.torrentCompleted,
                bytes = state.protocolStats.torrentBytes,
                uploadedBytes = state.protocolStats.torrentUploadedBytes,
                modifier = Modifier.weight(1f)
              )
            }
          }
        }
      }

      // Storage Overview Card
      item {
        PremiumGlassCard(
          elevated = true,
          contentPadding = PaddingValues(18.dp)
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Storage Overview", style = JaasTheme.typography.cardTitle)
            val usedStr = FileCategorizer.formatBytes(state.storageInternalUsedBytes)
            val totalStr = FileCategorizer.formatBytes(state.storageInternalTotalBytes)
            Text("Device Storage Used: $usedStr / $totalStr", style = JaasTheme.typography.secondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.storageInternalTotalBytes > 0L) {
              val ratio = (state.storageInternalUsedBytes.toFloat() / state.storageInternalTotalBytes.toFloat()).coerceIn(0f, 1f)
              ExpressiveLinearProgressBar(progress = ratio, barHeight = 10.dp, showStopDot = true)
            }
          }
        }
      }
    }
  }
}

@Composable
fun MetricCard(
  title: String,
  value: String,
  subtitle: String,
  icon: ImageVector,
  modifier: Modifier = Modifier
) {
  PremiumGlassCard(
    elevated = false,
    contentPadding = PaddingValues(14.dp),
    modifier = modifier
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(title, style = JaasTheme.typography.secondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
      }
      Text(value, style = JaasTheme.typography.screenTitle, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
      Text(subtitle, style = JaasTheme.typography.metadata, color = MaterialTheme.colorScheme.primary)
    }
  }
}

@Composable
fun ProtocolCard(
  title: String,
  total: Int,
  completed: Int,
  bytes: Long,
  uploadedBytes: Long = 0L,
  modifier: Modifier = Modifier
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = JaasTheme.colors.glassSurfaceElevated,
    modifier = modifier
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      Text(title, style = JaasTheme.typography.cardTitle)
      Text("Tasks: $total ($completed completed)", style = JaasTheme.typography.secondary)
      Text("Downloaded: ${FileCategorizer.formatBytes(bytes)}", style = JaasTheme.typography.metadata, color = MaterialTheme.colorScheme.primary)
      if (uploadedBytes > 0L) {
        Text("Uploaded: ${FileCategorizer.formatBytes(uploadedBytes)}", style = JaasTheme.typography.metadata, color = MaterialTheme.colorScheme.tertiary)
      }
    }
  }
}

@Composable
fun TrendBarChart(trends: List<DailyTrend>) {
  val primaryColor = MaterialTheme.colorScheme.primary
  val maxCount = trends.maxOfOrNull { it.completedCount }?.coerceAtLeast(1) ?: 1

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Canvas(
      modifier = Modifier
        .fillMaxWidth()
        .height(130.dp)
    ) {
      val width = size.width
      val height = size.height
      val barWidth = (width / (trends.size * 2).toFloat()).coerceIn(8.dp.toPx(), 36.dp.toPx())
      val spacing = (width - (barWidth * trends.size)) / (trends.size + 1).coerceAtLeast(1)

      trends.forEachIndexed { index, trend ->
        val barHeight = (trend.completedCount.toFloat() / maxCount.toFloat()) * (height - 20f)
        val left = spacing + index * (barWidth + spacing)
        val top = height - barHeight - 16f

        drawRect(
          color = primaryColor,
          topLeft = Offset(left, top),
          size = Size(barWidth, barHeight)
        )
      }
    }
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      trends.forEach { trend ->
        Text(
          text = "${trend.dateLabel} (${trend.completedCount})",
          style = JaasTheme.typography.metadata,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    }
  }
}

private fun buildCsvReport(state: AnalyticsUiState): String {
  val sb = StringBuilder()
  sb.append("Metric,Value\n")
  sb.append("Period,${state.period.label}\n")
  sb.append("Total Downloads,${state.totalDownloads}\n")
  sb.append("Completed Downloads,${state.completedDownloads}\n")
  sb.append("Active Downloads,${state.activeDownloads}\n")
  sb.append("Failed Downloads,${state.failedDownloads}\n")
  sb.append("Cancelled Downloads,${state.cancelledDownloads}\n")
  sb.append("Total Data Downloaded (Bytes),${state.totalDataDownloadedBytes}\n")
  sb.append("Success Rate (%),${state.successRatePercent}\n")
  sb.append("HTTP Total,${state.protocolStats.httpTotal}\n")
  sb.append("HTTP Completed,${state.protocolStats.httpCompleted}\n")
  sb.append("HTTP Bytes,${state.protocolStats.httpBytes}\n")
  sb.append("Torrent Total,${state.protocolStats.torrentTotal}\n")
  sb.append("Torrent Completed,${state.protocolStats.torrentCompleted}\n")
  sb.append("Torrent Bytes,${state.protocolStats.torrentBytes}\n")
  sb.append("Torrent Uploaded Bytes,${state.protocolStats.torrentUploadedBytes}\n")
  return sb.toString()
}

private fun buildJsonReport(state: AnalyticsUiState): String {
  return """
    {
      "period": "${state.period.label}",
      "totalDownloads": ${state.totalDownloads},
      "completedDownloads": ${state.completedDownloads},
      "activeDownloads": ${state.activeDownloads},
      "failedDownloads": ${state.failedDownloads},
      "cancelledDownloads": ${state.cancelledDownloads},
      "totalDataDownloadedBytes": ${state.totalDataDownloadedBytes},
      "successRatePercent": ${state.successRatePercent},
      "protocolStats": {
        "httpTotal": ${state.protocolStats.httpTotal},
        "httpCompleted": ${state.protocolStats.httpCompleted},
        "httpBytes": ${state.protocolStats.httpBytes},
        "torrentTotal": ${state.protocolStats.torrentTotal},
        "torrentCompleted": ${state.protocolStats.torrentCompleted},
        "torrentBytes": ${state.protocolStats.torrentBytes},
        "torrentUploadedBytes": ${state.protocolStats.torrentUploadedBytes}
      }
    }
  """.trimIndent()
}
