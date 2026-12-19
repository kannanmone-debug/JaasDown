package com.example.ui.scheduler

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.entity.DownloadScheduleEntity
import com.example.ui.components.ExpressiveChip
import com.example.ui.components.ExpressiveRoundTonalIconButton
import com.example.ui.components.ExpressiveSwitch
import com.example.ui.components.expressivePressScale
import com.example.ui.grabber.LinkValidationManager
import com.example.ui.theme.JaasTheme
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun SchedulerScreen(
  viewModel: DownloadScheduleViewModel,
  onBack: () -> Unit = {}
) {
  val state by viewModel.uiState.collectAsState()
  var showAddDialog by remember { mutableStateOf(false) }
  var editingSchedule by remember { mutableStateOf<DownloadScheduleEntity?>(null) }

  Scaffold(
    containerColor = Color.Transparent,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    floatingActionButton = {
      val fabInteraction = remember { MutableInteractionSource() }
      ExtendedFloatingActionButton(
        onClick = {
          editingSchedule = null
          showAddDialog = true
        },
        interactionSource = fabInteraction,
        shape = RoundedCornerShape(JaasTheme.radius.buttonLarge),
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        icon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(JaasTheme.iconSize.lg)) },
        text = { Text("Add schedule", style = JaasTheme.typography.button) },
        modifier = Modifier
          .height(52.dp)
          .navigationBarsPadding()
          .expressivePressScale(fabInteraction)
      )
    }
  ) { padding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding)
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .statusBarsPadding()
          .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        IconButton(
          onClick = onBack,
          modifier = Modifier.size(48.dp)
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Back",
            tint = MaterialTheme.colorScheme.onBackground
          )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = "Scheduler",
          style = JaasTheme.typography.screenTitle,
          color = MaterialTheme.colorScheme.onBackground
        )
      }

      if (state.schedules.isEmpty()) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
          contentAlignment = Alignment.Center
        ) {
          Card(
            shape = RoundedCornerShape(JaasTheme.radius.card),
            colors = CardDefaults.cardColors(containerColor = JaasTheme.colors.glassSurface),
            border = androidx.compose.foundation.BorderStroke(
              JaasTheme.elevation.glassBorderWidth,
              JaasTheme.colors.glassBorder.copy(alpha = 0.45f)
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Box(
                modifier = Modifier
                  .size(44.dp)
                  .clip(RoundedCornerShape(JaasTheme.radius.buttonSmall))
                  .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
              ) {
                Icon(
                  imageVector = Icons.Default.Schedule,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.size(24.dp)
                )
              }
              Text(
                text = "No scheduled downloads",
                style = JaasTheme.typography.cardTitle
              )
            }
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(
            start = JaasTheme.spacing.screenHorizontal,
            end = JaasTheme.spacing.screenHorizontal,
            top = 6.dp,
            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 80.dp
          ),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          items(state.schedules, key = { it.id }) { schedule ->
            ScheduleCard(
              schedule = schedule,
              onStartNow = { viewModel.startNow(schedule) },
              onCancel = { viewModel.cancelSchedule(schedule) },
              onDelete = { viewModel.deleteSchedule(schedule) },
              onEdit = {
                editingSchedule = schedule
                showAddDialog = true
              }
            )
          }
        }
      }
    }

    if (showAddDialog) {
      ScheduleDialog(
        scheduleToEdit = editingSchedule,
        onDismiss = { showAddDialog = false },
        onConfirm = { url, filename, dest, time, constraint, charging, retry ->
          viewModel.createOrUpdateSchedule(
            id = editingSchedule?.id ?: 0L,
            sourceUrl = url,
            filename = filename,
            destinationUri = dest,
            scheduledAt = time,
            priority = 0,
            networkConstraint = constraint,
            chargingRequired = charging,
            retryLimit = retry
          )
          showAddDialog = false
        }
      )
    }
  }
}

@Composable
fun ScheduleCard(
  schedule: DownloadScheduleEntity,
  onStartNow: () -> Unit,
  onCancel: () -> Unit,
  onDelete: () -> Unit,
  onEdit: () -> Unit
) {
  var menuExpanded by remember { mutableStateOf(false) }
  val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
  val timeStr = dateFormat.format(Date(schedule.scheduledAt))

  Card(
    shape = RoundedCornerShape(JaasTheme.radius.card),
    colors = CardDefaults.cardColors(containerColor = JaasTheme.colors.glassSurface),
    border = androidx.compose.foundation.BorderStroke(
      JaasTheme.elevation.glassBorderWidth,
      JaasTheme.colors.glassBorder.copy(alpha = 0.45f)
    ),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    modifier = Modifier.fillMaxWidth()
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(18.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(48.dp)
          .clip(RoundedCornerShape(16.dp))
          .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = Icons.Default.Schedule,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.size(22.dp)
        )
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
          text = schedule.filename,
          style = JaasTheme.typography.cardTitle,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Text(
          text = "$timeStr · ${schedule.status}",
          style = JaasTheme.typography.secondary,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
          text = "Network: ${schedule.networkConstraint} · Charging: ${if (schedule.chargingRequired) "Yes" else "No"}",
          style = JaasTheme.typography.metadata,
          color = MaterialTheme.colorScheme.primary
        )
      }
      Box {
        ExpressiveRoundTonalIconButton(
          onClick = { menuExpanded = true },
          icon = Icons.Default.MoreVert,
          contentDescription = "Schedule actions",
          containerColor = JaasTheme.colors.glassSurfaceElevated,
          contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
        DropdownMenu(
          expanded = menuExpanded,
          onDismissRequest = { menuExpanded = false },
          containerColor = JaasTheme.colors.glassSurfaceElevated
        ) {
          DropdownMenuItem(
            text = { Text("Start Now") },
            onClick = { menuExpanded = false; onStartNow() }
          )
          DropdownMenuItem(
            text = { Text("Edit") },
            onClick = { menuExpanded = false; onEdit() }
          )
          DropdownMenuItem(
            text = { Text("Cancel") },
            onClick = { menuExpanded = false; onCancel() }
          )
          DropdownMenuItem(
            text = { Text("Delete Schedule") },
            onClick = { menuExpanded = false; onDelete() }
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScheduleDialog(
  scheduleToEdit: DownloadScheduleEntity?,
  onDismiss: () -> Unit,
  onConfirm: (String, String, String, Long, String, Boolean, Int) -> Unit
) {
  val context = LocalContext.current
  var url by remember { mutableStateOf(scheduleToEdit?.sourceUrl ?: "") }
  var filename by remember { mutableStateOf(scheduleToEdit?.filename ?: "") }
  var networkConstraint by remember { mutableStateOf(scheduleToEdit?.networkConstraint ?: "ANY") }
  var chargingRequired by remember { mutableStateOf(scheduleToEdit?.chargingRequired ?: false) }
  var retryLimit by remember { mutableStateOf(scheduleToEdit?.retryLimit?.toString() ?: "3") }

  val calendar by remember {
    val cal = Calendar.getInstance()
    if (scheduleToEdit != null) {
      cal.timeInMillis = scheduleToEdit.scheduledAt
    } else {
      cal.add(Calendar.HOUR_OF_DAY, 1)
    }
    mutableStateOf(cal)
  }

  var timeStr by remember {
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    mutableStateOf(fmt.format(calendar.time))
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(JaasTheme.radius.card),
    containerColor = JaasTheme.colors.glassSurfaceElevated,
    title = {
      Text(
        if (scheduleToEdit == null) "Schedule Download" else "Edit Schedule",
        style = MaterialTheme.typography.titleLarge
      )
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        TextField(
          value = url,
          onValueChange = {
            url = it
            if (filename.isBlank() || filename == "download_file") {
              filename = LinkValidationManager.extractFilenameFromUrl(it)
            }
          },
          label = { Text("Download URL") },
          shape = RoundedCornerShape(16.dp),
          colors = TextFieldDefaults.colors(
            focusedContainerColor = JaasTheme.colors.glassSurfaceElevated,
            unfocusedContainerColor = JaasTheme.colors.glassSurface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
          ),
          modifier = Modifier.fillMaxWidth(),
          singleLine = true
        )
        TextField(
          value = filename,
          onValueChange = { filename = it },
          label = { Text("Filename") },
          shape = RoundedCornerShape(16.dp),
          colors = TextFieldDefaults.colors(
            focusedContainerColor = JaasTheme.colors.glassSurfaceElevated,
            unfocusedContainerColor = JaasTheme.colors.glassSurface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
          ),
          modifier = Modifier.fillMaxWidth(),
          singleLine = true
        )
        TextField(
          value = timeStr,
          onValueChange = {},
          readOnly = true,
          label = { Text("Scheduled Time") },
          shape = RoundedCornerShape(16.dp),
          colors = TextFieldDefaults.colors(
            focusedContainerColor = JaasTheme.colors.glassSurfaceElevated,
            unfocusedContainerColor = JaasTheme.colors.glassSurface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
          ),
          modifier = Modifier.fillMaxWidth(),
          trailingIcon = {
            IconButton(onClick = {
              DatePickerDialog(
                context,
                { _, year, month, dayOfMonth ->
                  calendar.set(Calendar.YEAR, year)
                  calendar.set(Calendar.MONTH, month)
                  calendar.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                  TimePickerDialog(
                    context,
                    { _, hourOfDay, minute ->
                      calendar.set(Calendar.HOUR_OF_DAY, hourOfDay)
                      calendar.set(Calendar.MINUTE, minute)
                      val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                      timeStr = fmt.format(calendar.time)
                    },
                    calendar.get(Calendar.HOUR_OF_DAY),
                    calendar.get(Calendar.MINUTE),
                    true
                  ).show()
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)
              ).show()
            }) {
              Icon(Icons.Default.Schedule, contentDescription = "Pick Date/Time")
            }
          }
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Network", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("ANY", "WIFI", "UNMETERED").forEach { constraint ->
              ExpressiveChip(
                selected = networkConstraint == constraint,
                label = constraint,
                onClick = { networkConstraint = constraint }
              )
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text("Require Charging", style = MaterialTheme.typography.bodyMedium)
          ExpressiveSwitch(checked = chargingRequired, onCheckedChange = { chargingRequired = it })
        }

        TextField(
          value = retryLimit,
          onValueChange = { retryLimit = it },
          label = { Text("Retry Limit") },
          shape = RoundedCornerShape(16.dp),
          colors = TextFieldDefaults.colors(
            focusedContainerColor = JaasTheme.colors.glassSurfaceElevated,
            unfocusedContainerColor = JaasTheme.colors.glassSurface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
          ),
          modifier = Modifier.fillMaxWidth(),
          singleLine = true
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (LinkValidationManager.isValidDownloadUrl(url)) {
            onConfirm(
              url.trim(),
              filename.ifBlank { "download" },
              "",
              calendar.timeInMillis,
              networkConstraint,
              chargingRequired,
              retryLimit.toIntOrNull() ?: 3
            )
          }
        },
        shape = RoundedCornerShape(18.dp)
      ) {
        Text("Save Schedule")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    }
  )
}
