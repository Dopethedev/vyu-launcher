package dev.vyu.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

@Composable
internal fun OrganizePanel() {
    val ui = LocalSession.current
    val home = ui.home
    val catalog = LocalInventory.current
    val accent = LocalPalette.current.accent
    val planner = remember(home, catalog, LocalConfiguration.current) {
        Organizer(home, catalog.mapValues { (_, app) -> classify(app.label, app.category) }) {
            ui.activity.getString(it.label)
        }
    }
    var favorites by remember(planner) { mutableStateOf(planner.initial) }
    var picking by remember { mutableStateOf(false) }
    var inspected by remember(planner, favorites) { mutableStateOf<Tile?>(null) }
    val plan = remember(planner, favorites) { planner.arrange(favorites) }
    val grid = remember(plan) { plan.slots.drop(DOCK).filterNotNull() }
    val apps = remember(planner) { planner.choices.map { Tile(it) } }
    val items = if (picking) apps else grid
    val ranks = remember(favorites) { favorites.withIndex().associate { it.value to (it.index + 1) } }
    val count = remember(grid) { grid.sumOf { if (it.folder) it.children.size else if (it.id == CLOCK) 0 else 1 } }
    val canRestore = ui.model.canRestoreArrangement
    BackHandler(enabled = ui.panel == Panel.Organize && (picking || inspected != null)) {
        if (picking) picking = false else inspected = null
    }
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp, vertical=12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.SpaceBetween) {
            TextButton(onClick={ ui.back() }, contentPadding=PaddingValues(horizontal=6.dp)) {
                Text(stringResource(R.string.cancel), color=Color.White)
            }
            Button(onClick={
                if (picking) picking=false
                else if (home == ui.home) ui.applyArrangement(plan)
            }, enabled=picking || plan != home, colors=ButtonDefaults.buttonColors(containerColor=accent, contentColor=Color.Black)) {
                Text(stringResource(if (picking) R.string.done else R.string.apply_arrangement),
                    fontWeight=FontWeight.SemiBold)
            }
        }
        Column(Modifier.weight(1f, fill=false)) {
            // Keep controls reachable on short screens, including in landscape.
            val columns = ui.columns.coerceAtMost(5)
            key(picking) {
                LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxWidth(),
                    verticalArrangement=Arrangement.spacedBy(6.dp), contentPadding=PaddingValues(vertical=6.dp)) {
                    item(span={ GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.padding(start=6.dp, end=6.dp, bottom=7.dp)) {
                            Text(stringResource(if (picking) R.string.organize_picks else R.string.organize_title),
                                fontSize=25.sp, fontWeight=FontWeight.Bold)
                            Text(if (picking) stringResource(R.string.organize_guide) else
                                stringResource(R.string.organize_count, count, grid.count(Tile::folder)),
                                Modifier.padding(top=5.dp), fontSize=14.sp, color=Color.White.copy(.8f))
                        }
                    }
                    if (!picking && apps.isNotEmpty()) item(span={ GridItemSpan(maxLineSpan) }) {
                        Row(Modifier.fillMaxWidth().padding(bottom=7.dp).clip(RoundedCornerShape(18.dp))
                            .background(accent.copy(.12f)).clickable { inspected=null; picking=true }
                            .heightIn(min=50.dp).padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                            Text(stringResource(if (favorites.isEmpty()) R.string.organize_favorites else R.string.organize_edit),
                                Modifier.weight(1f), fontWeight=FontWeight.SemiBold, fontSize=15.sp, color=accent)
                            if (favorites.isNotEmpty()) Text(favorites.size.toString(), color=accent)
                            Text("›", Modifier.padding(start=12.dp), fontSize=24.sp, color=accent)
                        }
                    }
                    items(items,key={ it.id }) { tile ->
                        val title = when {
                            tile.folder -> tile.title
                            tile.id == CLOCK -> stringResource(R.string.time)
                            else -> catalog[tile.id]?.label ?: stringResource(R.string.unavailable)
                        }
                        val rank = if (picking) ranks[tile.id] else null
                        val selected = rank != null || inspected?.id == tile.id
                        val action = when {
                            picking -> Modifier.toggleable(selected, role=Role.Checkbox) {
                                favorites=if (it) favorites+tile.id else favorites-tile.id
                            }
                            tile.folder -> {
                                val hint = stringResource(R.string.organize_in_folder, title, tile.children.size)
                                Modifier.semantics { contentDescription=hint }.clickable {
                                    inspected=if (selected) null else tile
                                }
                            }
                            else -> Modifier
                        }
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                            .background(if (selected) accent.copy(.14f) else Color.Transparent)
                            .then(action).padding(vertical=6.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                            Box {
                                Face(tile, 44.dp)
                                if (rank != null) Box(Modifier.align(Alignment.TopEnd).offset(5.dp,(-4).dp)
                                    .background(accent, CircleShape).sizeIn(minWidth=21.dp, minHeight=21.dp),
                                    contentAlignment=Alignment.Center) {
                                    Text(rank.toString(), color=Color.Black, fontSize=12.sp, fontWeight=FontWeight.Bold)
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(title, fontSize=12.sp, maxLines=1, overflow=TextOverflow.Ellipsis,
                                fontWeight=FontWeight.Medium)
                        }
                    }
                }
            }
        }
        if (!picking) {
            val folder = inspected
            if (folder != null) {
                Text(folder.title, Modifier.padding(start=6.dp, top=6.dp), fontWeight=FontWeight.SemiBold, color=accent)
                Text(folder.children.joinToString(" · ") { catalog[it]?.label ?: ui.activity.getString(R.string.unavailable) },
                    Modifier.padding(6.dp).heightIn(max=85.dp).verticalScroll(rememberScrollState()),
                    fontSize=13.sp, color=Color.White.copy(.9f))
            } else if (canRestore) {
                TextButton(onClick={ ui.applyArrangement(null) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.restore_arrangement), color=accent)
                }
            } else Text(stringResource(R.string.organize_foot), Modifier.padding(6.dp),
                fontSize=13.sp, color=Color.White.copy(.74f))
        }
    }
}
