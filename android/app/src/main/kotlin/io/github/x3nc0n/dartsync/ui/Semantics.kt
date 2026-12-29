package io.github.x3nc0n.dartsync.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics

fun Modifier.clearAndDescribe(description: String) = clearAndSetSemantics { contentDescription = description }

fun Modifier.selectedSemantics(on: Boolean) = semantics { selected = on }
