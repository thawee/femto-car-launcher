package io.github.seijikohara.femto.ui.camp.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.composables.icons.lucide.ClipboardPaste
import com.composables.icons.lucide.Lucide
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.camp.CampLink
import io.github.seijikohara.femto.data.camp.campLinkUrlOrNull
import io.github.seijikohara.femto.data.camp.campMapIdOrNull
import io.github.seijikohara.femto.data.places.capPlaceName
import io.github.seijikohara.femto.ui.common.DialogButton
import io.github.seijikohara.femto.ui.common.DialogFullscreenEffect
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import kotlinx.coroutines.launch

/**
 * Edit [link], or name and paste a new one. Pasting what a maps app shares fills the name too, from the words before
 * the address; a My Maps map brings its own name, so that one may stay empty. [onDelete] is null for a new link.
 */
@Composable
internal fun CampLinkDialog(
    link: CampLink,
    onSave: (name: String, url: String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(link.name) }
    var address by remember { mutableStateOf(link.url) }
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val url = campLinkUrlOrNull(address)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (onDelete == null) R.string.camp_add_link else R.string.camp_edit_link)) },
        text = {
            DialogFullscreenEffect()
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
            ) {
                Text(text = stringResource(R.string.camp_link_hint), style = MaterialTheme.typography.bodyLarge)
                CampButton(
                    icon = Lucide.ClipboardPaste,
                    label = stringResource(R.string.camp_paste),
                    onClick = {
                        scope.launch {
                            val pasted =
                                clipboard
                                    .getClipEntry()
                                    ?.clipData
                                    ?.takeIf { it.itemCount > 0 }
                                    ?.getItemAt(0)
                                    ?.coerceToText(context)
                                    ?.toString()
                                    .orEmpty()
                            val found = campLinkUrlOrNull(pasted)
                            if (found != null) {
                                address = found
                                if (name.isBlank()) name = capPlaceName(pasted.substringBefore(found).trim())
                            }
                        }
                    },
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = address.isNotBlank() && url == null,
                    label = { Text(stringResource(R.string.camp_link_address)) },
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = capPlaceName(it) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.camp_link_name)) },
                )
            }
        },
        confirmButton = {
            DialogButton(
                label = stringResource(R.string.camp_save),
                enabled = url != null && (name.isNotBlank() || campMapIdOrNull(url) != null),
                onClick = {
                    url?.let { onSave(name.trim(), it) }
                    onDismiss()
                },
            )
        },
        dismissButton = {
            onDelete?.let { delete ->
                DialogButton(
                    label = stringResource(R.string.camp_delete),
                    onClick = {
                        delete()
                        onDismiss()
                    },
                )
            }
            DialogButton(label = stringResource(R.string.settings_cancel), onClick = onDismiss)
        },
    )
}
