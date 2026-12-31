package com.victronapp.ui

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp

/** De licentie van RESS en die van de gebruikte onderdelen, uit assets/licenties.txt. */
@Composable
fun LicensesDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val parts = remember { context.assets.open("licenties.txt").bufferedReader().use { it.readText() }.split("\n\n") }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Sluiten") } },
        title = { Text("Licenties") },
        text = { LazyColumn { items(parts) { Text(it + "\n", fontSize = 12.sp, lineHeight = 16.sp) } } },
    )
}
