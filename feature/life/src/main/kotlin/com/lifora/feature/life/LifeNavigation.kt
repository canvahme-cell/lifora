package com.lifora.feature.life

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.lifora.core.model.records.RecordKind
import kotlinx.serialization.Serializable

/** Bottom-bar Tasks tab. */
@Serializable data object TasksHomeRoute

/** Opens the right editor for any record kind (new when id is empty). */
@Serializable
data class RecordEditRoute(
    val id: String = "",
    val kind: String = "",
    val projectId: String = "",
    val parentId: String = "",
    val collectionId: String = "",
    val personId: String = "",
    val title: String = "",
    val body: String = "",
    val dueAt: Long = 0,
    /** Inbox item this came from: it leaves the Inbox only when the record is saved. */
    val inboxId: String = "",
    /** A new task that is a call reminder: opens the contact picker and rings as an alarm. */
    val call: Boolean = false,
    /** A new health record of this type (HealthType name): each Health tab opens its own form. */
    val healthType: String = "",
    /** A new medicine or test given by this prescription. */
    val prescriptionId: String = "",
)

@Serializable data object CalendarRoute

@Serializable data object HabitsRoute

@Serializable data object GoalsRoute

@Serializable data object ProjectsRoute

@Serializable data class ProjectRoute(val id: String)

@Serializable data object NotesRoute

@Serializable data object HealthRoute

@Serializable data object DocsRoute

@Serializable data object AssetsRoute

@Serializable data object CollectionsRoute

@Serializable data class CollectionRoute(val id: String)

@Serializable data class CollectionDefRoute(val id: String = "")

/** Opens a record: a page to read it first (tasks, health, documents, valuables), the editor for the rest. */
fun NavController.openRecord(id: String, kind: String) {
    when (kind) {
        RecordKind.PROJECT.name -> navigate(ProjectRoute(id))
        RecordKind.IDEA.name -> navigate(IdeaRoute(id))
        RecordKind.TASK.name -> navigate(TaskDetailRoute(id))
        RecordKind.HEALTH.name -> navigate(HealthDetailRoute(id))
        RecordKind.DOCUMENT.name, RecordKind.ASSET.name, RecordKind.GUIDE.name -> navigate(RecordDetailRoute(id))
        RecordKind.NOTE.name, RecordKind.JOURNAL.name -> navigate(NoteDetailRoute(id))
        else -> navigate(RecordEditRoute(id = id, kind = kind))
    }
}

/** Opens the editor of an existing record. */
fun NavController.editRecord(id: String, kind: String) = navigate(RecordEditRoute(id = id, kind = kind))

fun NavController.newRecord(kind: RecordKind, projectId: String = "", personId: String = "", collectionId: String = "", title: String = "", body: String = "") =
    navigate(RecordEditRoute(kind = kind.name, projectId = projectId, personId = personId, collectionId = collectionId, title = title, body = body))

fun NavGraphBuilder.lifeGraph(nav: NavController, onOpenRecurring: (String) -> Unit = {}) {
    composable<CalendarRoute> {
        CalendarScreen(
            onBack = { nav.popBackStack() },
            onNewTask = { at -> nav.navigate(RecordEditRoute(kind = RecordKind.TASK.name, dueAt = at)) },
            onOpenRecurring = onOpenRecurring,
        )
    }
    composable<HabitsRoute> { HabitsScreen(onBack = { nav.popBackStack() }) }
    composable<TimelineRoute> { TimelineScreen(onBack = { nav.popBackStack() }) }
    composable<MatrixRoute> { MatrixScreen(onBack = { nav.popBackStack() }, onOpenTask = { nav.openRecord(it, RecordKind.TASK.name) }) }
    composable<FocusRoute> { FocusScreen(onBack = { nav.popBackStack() }) }
    composable<HealthTrendsRoute> { HealthTrendsScreen(onBack = { nav.popBackStack() }) }
    composable<EmergencyRoute> { EmergencyScreen(onBack = { nav.popBackStack() }) }
    composable<GoalsRoute> { GoalsScreen(onBack = { nav.popBackStack() }) }
    val back: () -> Unit = { nav.popBackStack() }
    composable<TasksHomeRoute> {
        TasksScreen(
            onOpenTask = { nav.openRecord(it, RecordKind.TASK.name) },
            onNewTask = { nav.newRecord(RecordKind.TASK) },
            onNewCall = { nav.navigate(RecordEditRoute(kind = RecordKind.TASK.name, call = true)) },
            onProjects = { nav.navigate(ProjectsRoute) },
            onMatrix = { nav.navigate(MatrixRoute) },
            onFocus = { nav.navigate(FocusRoute) },
        )
    }
    composable<RecordEditRoute> { entry ->
        when (entry.toRoute<RecordEditRoute>().kind) {
            RecordKind.TASK.name -> TaskEditorScreen(back)
            RecordKind.PROJECT.name -> ProjectEditorScreen(back)
            RecordKind.HEALTH.name -> HealthEditorScreen(back)
            RecordKind.DOCUMENT.name -> DocEditorScreen(back)
            RecordKind.GUIDE.name -> GuideEditorScreen(back)
            RecordKind.ASSET.name -> AssetEditorScreen(back)
            RecordKind.COLLECTION_ITEM.name -> CollectionItemEditorScreen(back)
            else -> NoteEditorScreen(back)
        }
    }
    composable<ProjectsRoute> {
        ProjectsScreen(back, onOpen = { nav.navigate(ProjectRoute(it)) }, onNew = { nav.newRecord(RecordKind.PROJECT) }, onOpenIdea = { nav.navigate(IdeaRoute(it)) }, onNewIdea = { nav.newRecord(RecordKind.IDEA, projectId = it.orEmpty()) })
    }
    composable<IdeaRoute> {
        IdeaScreen(onBack = back, onEdit = { nav.navigate(RecordEditRoute(id = it, kind = RecordKind.IDEA.name)) })
    }
    composable<ProjectRoute> {
        ProjectDetailScreen(
            onBack = back,
            onEdit = { nav.navigate(RecordEditRoute(id = it, kind = RecordKind.PROJECT.name)) },
            onOpenTask = { nav.openRecord(it, RecordKind.TASK.name) },
            onOpenNote = { nav.openRecord(it, RecordKind.NOTE.name) },
            onNewNote = { nav.newRecord(RecordKind.NOTE, projectId = it) },
            onOpenIdea = { nav.navigate(IdeaRoute(it)) },
            onNewIdea = { nav.newRecord(RecordKind.IDEA, projectId = it.orEmpty()) },
            onOpenSketch = { id -> nav.navigate(NoteDetailRoute(id, sketch = true)) },
        )
    }
    composable<NotesRoute> {
        NotesScreen(
            back,
            onOpen = { id -> nav.navigate(NoteDetailRoute(id)) },
            onNewNote = { nav.newRecord(RecordKind.NOTE) },
            onNewJournal = { nav.newRecord(RecordKind.JOURNAL) },
            onOpenSketch = { id -> nav.navigate(NoteDetailRoute(id, sketch = true)) },
        )
    }
    composable<HealthRoute> {
        HealthScreen(
            back,
            onOpen = { nav.openRecord(it, RecordKind.HEALTH.name) },
            onOpenMedicine = { id, name -> nav.navigate(MedicineDetailRoute(id, name)) },
            onNew = { person, type -> nav.navigate(RecordEditRoute(kind = RecordKind.HEALTH.name, personId = person, healthType = type.name)) },
            onTrends = { nav.navigate(HealthTrendsRoute) },
            onEmergency = { nav.navigate(EmergencyRoute) },
            onOpenGuide = { nav.openRecord(it, RecordKind.GUIDE.name) },
            onNewGuide = { type -> nav.navigate(RecordEditRoute(kind = RecordKind.GUIDE.name, healthType = type)) },
        )
    }
    composable<TaskDetailRoute> {
        TaskDetailScreen(
            onBack = back,
            onEdit = { nav.editRecord(it, RecordKind.TASK.name) },
            onOpenTask = { nav.navigate(TaskDetailRoute(it)) },
            onOpenProject = { nav.navigate(ProjectRoute(it)) },
        )
    }
    composable<HealthDetailRoute> {
        HealthDetailScreen(
            onBack = back,
            onEdit = { nav.editRecord(it, RecordKind.HEALTH.name) },
            onOpenHealth = { nav.navigate(HealthDetailRoute(it)) },
            onOpenMedicine = { id, name -> nav.navigate(MedicineDetailRoute(id, name)) },
            onNewLinked = { pid, person, type -> nav.navigate(RecordEditRoute(kind = RecordKind.HEALTH.name, personId = person, healthType = type.name, prescriptionId = pid)) },
        )
    }
    composable<MedicineDetailRoute> {
        MedicineDetailScreen(onBack = back, onEdit = { nav.editRecord(it, RecordKind.HEALTH.name) }, onOpenHealth = { nav.navigate(HealthDetailRoute(it)) })
    }
    composable<NoteDetailRoute> {
        val route = it.toRoute<NoteDetailRoute>()
        NoteDetailScreen(onBack = back, onEdit = { id, kind -> nav.editRecord(id, kind) }, startSketch = route.sketch)
    }
    composable<RecordDetailRoute> { RecordDetailScreen(onBack = back, onEdit = { id, kind -> nav.editRecord(id, kind) }) }
    composable<DocsRoute> {
        DocsScreen(back, onOpen = { nav.openRecord(it, RecordKind.DOCUMENT.name) }, onNew = { nav.newRecord(RecordKind.DOCUMENT) }, onOpenAsset = { nav.openRecord(it, RecordKind.ASSET.name) })
    }
    composable<AssetsRoute> {
        AssetsScreen(back, onOpen = { nav.openRecord(it, RecordKind.ASSET.name) }, onNew = { nav.newRecord(RecordKind.ASSET) })
    }
    composable<CollectionsRoute> {
        CollectionsScreen(back, onOpen = { nav.navigate(CollectionRoute(it)) }, onNew = { nav.navigate(CollectionDefRoute()) })
    }
    composable<CollectionDefRoute> { CollectionDefEditorScreen(back) }
    composable<CollectionRoute> {
        CollectionItemsScreen(
            back,
            onEditDef = { nav.navigate(CollectionDefRoute(it)) },
            onOpenItem = { nav.openRecord(it, RecordKind.COLLECTION_ITEM.name) },
            onNewItem = { nav.newRecord(RecordKind.COLLECTION_ITEM, collectionId = it) },
        )
    }
}
