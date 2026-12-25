package dev.pyforge.ide.feature.snippets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pyforge.ide.core.ui.AccentActionPill
import dev.pyforge.ide.core.ui.BentoCard
import dev.pyforge.ide.core.ui.JetBrainsMonoFamily
import dev.pyforge.ide.core.ui.PyForgeIcons
import dev.pyforge.ide.core.ui.PyForgePalette
import dev.pyforge.ide.core.ui.StatusTag

@Composable
fun SnippetsScreen(
    onOpenSnippet: (SnippetTemplate, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }

    val filtered = remember(query, selectedCategory) {
        SnippetLibrary.all.filter { item ->
            val catOk = selectedCategory == "All" || item.category == selectedCategory
            val q = query.trim().lowercase()
            val qOk = q.isEmpty() ||
                item.title.lowercase().contains(q) ||
                item.summary.lowercase().contains(q) ||
                item.category.lowercase().contains(q) ||
                item.tags.any { it.lowercase().contains(q) }
            catOk && qOk
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PyForgePalette.Canvas)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Snippets",
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            text = "Offline runnable templates with 1-tap Open & Run",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(12.dp))

        // Search input
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = PyForgePalette.Surface,
            border = BorderStroke(1.dp, PyForgePalette.Hairline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = PyForgeIcons.Search,
                    contentDescription = "Search snippets",
                    tint = PyForgePalette.TextTertiary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Filter by title, library, or tag...",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = PyForgePalette.TextTertiary,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = PyForgePalette.TextPrimary,
                        ),
                        cursorBrush = SolidColor(PyForgePalette.Accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Category pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SnippetLibrary.categories.forEach { cat ->
                val active = cat == selectedCategory
                Surface(
                    modifier = Modifier.clickable { selectedCategory = cat },
                    shape = RoundedCornerShape(8.dp),
                    color = if (active) PyForgePalette.AccentSurface else PyForgePalette.Surface,
                    border = BorderStroke(
                        1.dp,
                        if (active) PyForgePalette.Accent.copy(alpha = 0.5f) else PyForgePalette.Hairline,
                    ),
                ) {
                    Text(
                        text = cat,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 11.sp,
                        color = if (active) PyForgePalette.Accent else PyForgePalette.TextSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 18.dp),
        ) {
            items(filtered, key = { it.id }) { snippet ->
                BentoCard(padding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = snippet.title,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        StatusTag(snippet.category)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = snippet.summary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(PyForgePalette.Canvas)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = snippet.code.lines().take(3).joinToString("\n"),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = PyForgePalette.TextSecondary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            snippet.tags.take(2).forEach { tag ->
                                StatusTag(
                                    label = tag,
                                    color = PyForgePalette.TextSecondary,
                                    backgroundColor = PyForgePalette.SurfaceElevated,
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onOpenSnippet(snippet, false) },
                                shape = RoundedCornerShape(10.dp),
                                color = PyForgePalette.SurfaceElevated,
                                border = BorderStroke(1.dp, PyForgePalette.Hairline),
                            ) {
                                Text(
                                    text = "Open",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PyForgePalette.TextPrimary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                            AccentActionPill(
                                label = "Run",
                                icon = PyForgeIcons.Play,
                                onClick = { onOpenSnippet(snippet, true) },
                            )
                        }
                    }
                }
            }
        }
    }
}
