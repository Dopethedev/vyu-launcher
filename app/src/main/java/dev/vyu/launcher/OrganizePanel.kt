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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

@Composable
internal fun OrganizePanel() {
    val ui = LocalSession.current
    val exiting = ui.panel != Panel.Organize
    val liveCatalog = LocalInventory.current
    var frozenHome by remember { mutableStateOf(ui.home) }
    var frozenCatalog by remember { mutableStateOf(liveCatalog) }
    var frozenRestore by remember { mutableStateOf(ui.model.canRestoreArrangement) }
    if (!exiting) {
        SideEffect {
            frozenHome = ui.home
            frozenCatalog = liveCatalog
            frozenRestore = ui.model.canRestoreArrangement
        }
    }
    val home = if (exiting) frozenHome else ui.home
    val catalog = if (exiting) frozenCatalog else liveCatalog
    val canRestore = if (exiting) frozenRestore else ui.model.canRestoreArrangement
    val accent = LocalPalette.current.accent
    val planner = remember(home, catalog, LocalConfiguration.current) {
        Organizer(home, catalog.mapValues { (_, app) -> classify(app.label, app.category) }) {
            ui.activity.getString(it.label)
        }
    }
    var initialized by remember { mutableStateOf(false) }
    var favorites by remember { mutableStateOf(planner.initial) }
    var beforePick by remember { mutableStateOf<List<String>?>(null) }
    var picking by remember { mutableStateOf(false) }
    var inspected by remember { mutableStateOf<Tile?>(null) }
    LaunchedEffect(planner) {
        if (initialized) {
            val allowed = planner.choices.toHashSet()
            favorites = favorites.filter { it in allowed }
            beforePick = beforePick?.filter { it in allowed }
        } else {
            favorites = planner.initial
            initialized = true
        }
    }
    val plan = remember(planner, favorites) { planner.arrange(favorites) }
    val grid = remember(plan) { plan.slots.drop(DOCK).filterNotNull() }
    LaunchedEffect(grid) {
        inspected = inspected?.let { current -> grid.firstOrNull { it.folder && it.id == current.id } }
    }
    val apps = remember(planner) { planner.choices.map { Tile(it) } }
    val items = if (picking) apps else grid
    val ranks = remember(favorites) { favorites.withIndex().associate { it.value to (it.index + 1) } }
    val count = remember(grid) { grid.sumOf { if (it.folder) it.children.size else if (it.id == CLOCK) 0 else 1 } }
    val folders = remember(grid) { grid.count(Tile::folder) }
    fun cancelPicking() {
        beforePick?.let { favorites = it }
        beforePick = null
        picking = false
    }
    BackHandler(enabled = ui.panel == Panel.Organize && (picking || inspected != null)) {
        if (picking) cancelPicking() else inspected = null
    }
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp, vertical=12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.SpaceBetween) {
            TextButton(onClick={
                if (ui.panel != Panel.Organize) return@TextButton
                if (picking) cancelPicking() else ui.back()
            }, contentPadding=PaddingValues(horizontal=6.dp)) {
                Text(stringResource(R.string.cancel), color=Color.White)
            }
            Button(onClick={
                if (ui.panel != Panel.Organize) return@Button
                if (picking) {
                    beforePick = null
                    picking = false
                } else if (home == ui.home) ui.applyArrangement(plan)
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
                                stringResource(
                                    R.string.organize_pair,
                                    pluralStringResource(R.plurals.organize_apps, count, count),
                                    pluralStringResource(R.plurals.organize_folders, folders, folders)
                                ),
                                Modifier.padding(top=5.dp), fontSize=14.sp, color=Color.White.copy(.8f))
                        }
                    }
                    if (!picking && apps.isNotEmpty()) item(span={ GridItemSpan(maxLineSpan) }) {
                        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                        Row(Modifier.fillMaxWidth().padding(bottom=7.dp).clip(RoundedCornerShape(18.dp))
                            .background(accent.copy(.12f)).clickable {
                                if (ui.panel == Panel.Organize) {
                                    beforePick = favorites
                                    inspected = null
                                    picking = true
                                }
                            }
                            .heightIn(min=50.dp).padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                            Text(stringResource(if (favorites.isEmpty()) R.string.organize_favorites else R.string.organize_edit),
                                Modifier.weight(1f), fontWeight=FontWeight.SemiBold, fontSize=15.sp, color=accent)
                            if (favorites.isNotEmpty()) Text(favorites.size.toString(), color=accent)
                            Canvas(Modifier.padding(start=12.dp).size(16.dp)
                                .graphicsLayer { scaleX = if (rtl) -1f else 1f }
                                .clearAndSetSemantics {}) {
                                val w = size.width
                                val tip = Offset(.67f * w, .5f * w)
                                drawLine(accent, Offset(.36f * w, .19f * w), tip, .12f * w, StrokeCap.Round)
                                drawLine(accent, Offset(.36f * w, .81f * w), tip, .12f * w, StrokeCap.Round)
                            }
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
                                if (ui.panel == Panel.Organize) {
                                    favorites = if (it) favorites + tile.id else favorites - tile.id
                                }
                            }
                            tile.folder -> {
                                val hint = stringResource(
                                    R.string.organize_pair,
                                    title,
                                    pluralStringResource(R.plurals.organize_apps, tile.children.size, tile.children.size)
                                )
                                Modifier.clickable(role=Role.Button) {
                                    if (ui.panel == Panel.Organize) inspected = if (selected) null else tile
                                }.clearAndSetSemantics {
                                    contentDescription = hint
                                    role = Role.Button
                                }
                            }
                            else -> Modifier
                        }
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                            .background(if (selected) accent.copy(.14f) else Color.Transparent)
                            .then(action).padding(vertical=6.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                            Box {
                                Face(tile, 44.dp)
                                if (rank != null) Box(Modifier.align(Alignment.TopEnd).offset(2.dp,(-2).dp)
                                    .background(accent, CircleShape).sizeIn(minWidth=21.dp, minHeight=21.dp)
                                    .padding(horizontal=5.dp),
                                    contentAlignment=Alignment.Center) {
                                    Text(rank.toString(), color=Color.Black, fontSize=12.sp,
                                        fontWeight=FontWeight.Bold, maxLines=1)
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
                TextButton(onClick={ if (ui.panel == Panel.Organize) ui.applyArrangement(null) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.restore_arrangement), color=accent)
                }
            } else Text(stringResource(R.string.organize_foot), Modifier.padding(6.dp),
                fontSize=13.sp, color=Color.White.copy(.74f))
        }
    }
}
