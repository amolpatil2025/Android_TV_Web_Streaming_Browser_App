package com.patilweb.tvstreambrowser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.patilweb.tvstreambrowser.browser.BrowserDialog
import com.patilweb.tvstreambrowser.browser.BrowserViewModel
import com.patilweb.tvstreambrowser.browser.UrlUtils
import com.patilweb.tvstreambrowser.browser.WebViewController
import com.patilweb.tvstreambrowser.data.BookmarkEntity
import com.patilweb.tvstreambrowser.ui.components.AutoFocus
import com.patilweb.tvstreambrowser.ui.components.FocusButton
import com.patilweb.tvstreambrowser.ui.components.TvTextField

@Composable
fun BrowserDialogs(dialog: BrowserDialog, vm: BrowserViewModel, controller: WebViewController) {
    when (dialog) {
        is BrowserDialog.Permission -> ConfirmDialog(
            title = "Allow protected content?",
            message = dialog.message,
            confirmLabel = "Allow",
            dismissLabel = "Block",
            onConfirm = {
                vm.dismissDialog()
                dialog.onResult(true)
            },
            onDismiss = {
                vm.dismissDialog()
                dialog.onResult(false)
            },
        )

        is BrowserDialog.ExternalApp -> ConfirmDialog(
            title = dialog.title,
            message = dialog.message,
            confirmLabel = "Open",
            dismissLabel = "Cancel",
            onConfirm = {
                vm.dismissDialog()
                dialog.onConfirm()
            },
            onDismiss = vm::dismissDialog,
        )

        BrowserDialog.ConfirmClearAll -> ConfirmDialog(
            title = "Clear all browsing data?",
            message = "This removes cookies, site storage, cached files and history. You will be signed out of all websites.",
            confirmLabel = "Clear everything",
            dismissLabel = "Cancel",
            destructive = true,
            onConfirm = {
                vm.dismissDialog()
                controller.clearAllBrowsingData()
            },
            onDismiss = vm::dismissDialog,
        )

        is BrowserDialog.ConfirmClearSite -> ConfirmDialog(
            title = "Clear data for ${UrlUtils.siteKey(dialog.url).orEmpty()}?",
            message = "Removes this site's cookies and stored data. You will probably be signed out of this site. " +
                "Cached files can only be removed with Clear all browsing data.",
            confirmLabel = "Clear site data",
            dismissLabel = "Cancel",
            destructive = true,
            onConfirm = {
                vm.dismissDialog()
                controller.clearSiteData(dialog.url)
            },
            onDismiss = vm::dismissDialog,
        )

        is BrowserDialog.EditShortcut -> EditShortcutDialog(
            bookmark = dialog.bookmark,
            onSave = { title, url ->
                vm.saveBookmark(dialog.bookmark?.id, title, url)
                vm.dismissDialog()
            },
            onDelete = dialog.bookmark?.let { b ->
                {
                    vm.deleteBookmark(b.id)
                    vm.dismissDialog()
                }
            },
            onDismiss = vm::dismissDialog,
        )
    }
}

@Composable
private fun DialogSurface(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.width(560.dp),
    ) {
        Column(Modifier.padding(24.dp)) { content() }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    val confirmFocus = remember { FocusRequester() }
    val dismissFocus = remember { FocusRequester() }
    AutoFocus(if (destructive) dismissFocus else confirmFocus)
    Dialog(onDismissRequest = onDismiss) {
        DialogSurface {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(10.dp))
            Text(message, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FocusButton(text = confirmLabel, onClick = onConfirm, modifier = Modifier.focusRequester(confirmFocus))
                FocusButton(text = dismissLabel, onClick = onDismiss, modifier = Modifier.focusRequester(dismissFocus))
            }
        }
    }
}

@Composable
private fun EditShortcutDialog(
    bookmark: BookmarkEntity?,
    onSave: (title: String, url: String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(TextFieldValue(bookmark?.title.orEmpty())) }
    var url by remember { mutableStateOf(TextFieldValue(bookmark?.url.orEmpty())) }
    val saveFocus = remember { FocusRequester() }
    AutoFocus(saveFocus)
    Dialog(onDismissRequest = onDismiss) {
        DialogSurface {
            Text(if (bookmark == null) "New shortcut" else "Edit shortcut", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(14.dp))
            Text("Name", style = MaterialTheme.typography.labelLarge)
            TvTextField(value = title, onValueChange = { title = it }, placeholder = "e.g. Kick", imeAction = ImeAction.Next)
            Spacer(Modifier.height(10.dp))
            Text("Address", style = MaterialTheme.typography.labelLarge)
            TvTextField(
                value = url,
                onValueChange = { url = it },
                placeholder = "e.g. kick.com",
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FocusButton(
                    text = "Save",
                    enabled = url.text.isNotBlank(),
                    onClick = { onSave(title.text, url.text) },
                    modifier = Modifier.focusRequester(saveFocus),
                )
                if (onDelete != null) FocusButton(text = "Delete", onClick = onDelete)
                FocusButton(text = "Cancel", onClick = onDismiss)
            }
        }
    }
}
