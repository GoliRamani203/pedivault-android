package com.example.ui.children

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.BloodGroup
import com.example.model.ChildFormInput
import com.example.model.ChildProfile
import com.example.viewmodel.ChildrenActionState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditChildSheet(
    editingChild: ChildProfile?,
    actionState: ChildrenActionState,
    onDismiss: () -> Unit,
    onSave: (ChildFormInput) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var fullName by remember(editingChild?.id) { mutableStateOf(editingChild?.fullName.orEmpty()) }
    var dateOfBirth by remember(editingChild?.id) { mutableStateOf(editingChild?.dateOfBirth.orEmpty()) }
    var bloodGroup by remember(editingChild?.id) { mutableStateOf(editingChild?.bloodGroup ?: BloodGroup.UNKNOWN.label) }
    var allergies by remember(editingChild?.id) { mutableStateOf(editingChild?.allergies.orEmpty()) }
    var emergencyContactName by remember(editingChild?.id) { mutableStateOf(editingChild?.emergencyContactName.orEmpty()) }
    var emergencyContactPhone by remember(editingChild?.id) { mutableStateOf(editingChild?.emergencyContactPhone.orEmpty()) }
    var notes by remember(editingChild?.id) { mutableStateOf(editingChild?.notes.orEmpty()) }
    var showDatePicker by remember { mutableStateOf(false) }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                                timeZone = TimeZone.getTimeZone("UTC")
                            }
                            dateOfBirth = sdf.format(Date(millis))
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Select")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (editingChild == null) {
                        stringResource(R.string.children_add_title)
                    } else {
                        stringResource(R.string.children_edit_title)
                    },
                    style = MaterialTheme.typography.headlineSmall,
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_child_sheet_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                    )
                }
            }

            if (actionState.errorMessage != null) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = actionState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it },
                label = { Text(stringResource(R.string.field_full_name)) },
                singleLine = true,
                isError = actionState.fieldErrors.containsKey("fullName"),
                supportingText = actionState.fieldErrors["fullName"]?.let { msg -> { Text(msg) } },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("child_full_name_input"),
            )

            OutlinedTextField(
                value = dateOfBirth,
                onValueChange = { dateOfBirth = it },
                label = { Text(stringResource(R.string.field_dob)) },
                placeholder = { Text("2021-04-15") },
                singleLine = true,
                isError = actionState.fieldErrors.containsKey("dateOfBirth"),
                supportingText = actionState.fieldErrors["dateOfBirth"]?.let { msg -> { Text(msg) } },
                trailingIcon = {
                    IconButton(
                        onClick = { showDatePicker = true },
                        modifier = Modifier.testTag("pick_dob_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CalendarMonth,
                            contentDescription = stringResource(R.string.cd_pick_date),
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("child_dob_input"),
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.field_blood_group),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    BloodGroup.allLabels.forEach { group ->
                        FilterChip(
                            selected = bloodGroup == group,
                            onClick = { bloodGroup = group },
                            label = { Text(group, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("blood_group_chip_${group.replace("+", "pos").replace("-", "neg")}"),
                        )
                    }
                }
            }

            OutlinedTextField(
                value = allergies,
                onValueChange = { allergies = it },
                label = { Text(stringResource(R.string.field_allergies)) },
                placeholder = { Text("e.g., Peanuts, Penicillin (leave blank if none)") },
                minLines = 2,
                maxLines = 4,
                isError = actionState.fieldErrors.containsKey("allergies"),
                supportingText = actionState.fieldErrors["allergies"]?.let { msg -> { Text(msg) } },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("child_allergies_input"),
            )

            OutlinedTextField(
                value = emergencyContactName,
                onValueChange = { emergencyContactName = it },
                label = { Text(stringResource(R.string.field_emergency_name)) },
                singleLine = true,
                isError = actionState.fieldErrors.containsKey("emergencyContactName"),
                supportingText = actionState.fieldErrors["emergencyContactName"]?.let { msg -> { Text(msg) } },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("child_emergency_name_input"),
            )

            OutlinedTextField(
                value = emergencyContactPhone,
                onValueChange = { emergencyContactPhone = it },
                label = { Text(stringResource(R.string.field_emergency_phone)) },
                placeholder = { Text("+1 555-0192") },
                singleLine = true,
                isError = actionState.fieldErrors.containsKey("emergencyContactPhone"),
                supportingText = actionState.fieldErrors["emergencyContactPhone"]?.let { msg -> { Text(msg) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("child_emergency_phone_input"),
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.field_notes)) },
                minLines = 2,
                maxLines = 3,
                isError = actionState.fieldErrors.containsKey("notes"),
                supportingText = actionState.fieldErrors["notes"]?.let { msg -> { Text(msg) } },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("child_notes_input"),
            )

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !actionState.isSaving,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("cancel_child_button"),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        onSave(
                            ChildFormInput(
                                fullName = fullName,
                                dateOfBirth = dateOfBirth,
                                bloodGroup = bloodGroup,
                                allergies = allergies,
                                emergencyContactName = emergencyContactName,
                                emergencyContactPhone = emergencyContactPhone,
                                notes = notes,
                            )
                        )
                    },
                    enabled = !actionState.isSaving,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1.4f)
                        .height(50.dp)
                        .testTag("save_child_button"),
                ) {
                    if (actionState.isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Saving...")
                    } else {
                        Text(stringResource(R.string.action_save))
                    }
                }
            }
        }
    }
}
