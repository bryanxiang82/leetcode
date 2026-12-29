// ============================================================================
// DAY 1 & 2, LESSON 4: STATEFULWIDGET, STATE, SETSTATE(), AND SCAFFOLD
// File: lib/screens/home_screen.dart
// ============================================================================
// This file demonstrates the core engine of interactive Flutter apps:
//   1. `StatefulWidget` + `State<T>` two-class pattern
//   2. Mutable state variables (`_tasks`, `_selectedTabIndex`, `_dayFilter`)
//   3. `setState(() { ... })` to update UI reactively
//   4. `Scaffold` providing `appBar`, `body`, `floatingActionButton`, and
//      `bottomNavigationBar`
// ============================================================================

import 'package:flutter/material.dart';
import '../models/study_task.dart';
import '../widgets/stateless_concept_card.dart';
import 'interactive_sandbox_screen.dart';

/// PART 1 of a StatefulWidget: The immutable configuration class.
/// It receives inputs from its parent (`isDarkMode`, `onToggleTheme`) and
/// creates its companion `State` object via `createState()`.
class HomeScreen extends StatefulWidget {
  final bool isDarkMode;
  final VoidCallback onToggleTheme;

  const HomeScreen({
    super.key,
    required this.isDarkMode,
    required this.onToggleTheme,
  });

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

/// PART 2 of a StatefulWidget: The persistent `State<HomeScreen>` object.
/// Unlike the Widget configuration (which can be recreated often), this `State`
/// object stays alive in memory so `_tasks` and `_selectedTabIndex` are preserved!
class _HomeScreenState extends State<HomeScreen> {
  // ==========================================================================
  // CONCEPT: State (Mutable variables that drive the UI)
  // ==========================================================================
  // Leading underscore `_` in Dart makes a variable private to this file.
  late List<StudyTask> _tasks;
  int _selectedBottomTab = 0; // 0 = Curriculum List, 1 = Interactive Sandbox
  int? _dayFilter; // null = All Days, 1 = Day 1 only, 2 = Day 2 only
  bool _isLoadingBonus = false;

  /// `initState()` is called ONCE when this State object is first created.
  /// Use it to initialize data, start listeners, or kick off initial API calls.
  @override
  void initState() {
    super.initState();
    _tasks = List.of(StudyTask.initialCurriculum());
  }

  // ==========================================================================
  // CONCEPT: setState() in Action
  // ==========================================================================

  /// Example A: Toggling a task's completion status
  void _toggleTask(String id) {
    setState(() {
      _tasks = _tasks.map((task) {
        if (task.id == id) {
          return task.copyWith(isCompleted: !task.isCompleted);
        }
        return task;
      }).toList();
    });
  }

  /// Example B: Deleting a task from the list
  void _deleteTask(String id) {
    setState(() {
      _tasks.removeWhere((task) => task.id == id);
    });
  }

  /// Example C: Async State Update (Simulating a network request)
  Future<void> _loadBonusAsyncTask() async {
    if (_isLoadingBonus) return;

    // 1. Tell Flutter we are now loading -> rebuilds UI to show spinner
    setState(() {
      _isLoadingBonus = true;
    });

    // 2. Await the asynchronous Dart Future
    final bonusTask = await StudyTask.fetchBonusTaskFromServer();

    // Always check `mounted` after an `await` inside a State class in case the
    // user navigated away while the network request was still running.
    if (!mounted) return;

    // 3. Update list and stop spinner -> triggers another build()
    setState(() {
      _tasks.add(bonusTask);
      _isLoadingBonus = false;
    });

    ScaffoldMessenger.of(context).showSnackBar(
      const SnackBar(content: Text('Loaded bonus async lesson via setState()!')),
    );
  }

  /// Example D: Opening a Modal Dialog with `TextField` to add a custom note/concept
  Future<void> _showAddConceptDialog() async {
    final titleController = TextEditingController();
    final summaryController = TextEditingController();

    final newTask = await showDialog<StudyTask>(
      context: context,
      builder: (dialogContext) {
        return AlertDialog(
          title: const Text('Add Your Own Study Note'),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              TextField(
                controller: titleController,
                decoration: const InputDecoration(
                  labelText: 'Concept Name (e.g., ListView.builder)',
                ),
              ),
              const SizedBox(height: 12),
              TextField(
                controller: summaryController,
                decoration: const InputDecoration(
                  labelText: 'What did you learn about it?',
                ),
                maxLines: 3,
              ),
            ],
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(dialogContext),
              child: const Text('Cancel'),
            ),
            FilledButton(
              onPressed: () {
                if (titleController.text.trim().isEmpty) return;
                Navigator.pop(
                  dialogContext,
                  StudyTask(
                    id: DateTime.now().millisecondsSinceEpoch.toString(),
                    title: titleController.text.trim(),
                    conceptSummary: summaryController.text.trim().isEmpty
                        ? 'Custom study note added during practice.'
                        : summaryController.text.trim(),
                    codeSnippet: '// Added via AlertDialog + setState()',
                    topic: FlutterTopic.widgets,
                  ),
                );
              },
              child: const Text('Save'),
            ),
          ],
        );
      },
    );

    if (newTask != null) {
      setState(() {
        _tasks.add(newTask);
      });
    }
  }

  // Computed helper property derived from current state
  List<StudyTask> get _filteredTasks {
    if (_dayFilter == null) return _tasks;
    return _tasks.where((t) => t.topic.day == _dayFilter).toList();
  }

  // ==========================================================================
  // CONCEPT: build() + Scaffold
  // ==========================================================================
  @override
  Widget build(BuildContext context) {
    final completedCount = _tasks.where((t) => t.isCompleted).length;

    // `Scaffold` implements the standard Material Design visual layout structure.
    // Whenever you create a new page/screen in Flutter, wrap it in a `Scaffold`.
    return Scaffold(
      // 1. TOP APP BAR
      appBar: AppBar(
        title: const Text('Flutter 2-Day Masterclass'),
        actions: [
          // Async fetch demo button
          IconButton(
            tooltip: 'Simulate Async API Fetch',
            onPressed: _isLoadingBonus ? null : _loadBonusAsyncTask,
            icon: _isLoadingBonus
                ? const SizedBox(
                    width: 18,
                    height: 18,
                    child: CircularProgressIndicator(strokeWidth: 2),
                  )
                : const Icon(Icons.cloud_download_outlined),
          ),
          // Theme toggle button (calls parent's setState in main.dart)
          IconButton(
            tooltip: 'Toggle Light/Dark Theme',
            onPressed: widget.onToggleTheme,
            icon: Icon(
              widget.isDarkMode ? Icons.light_mode : Icons.dark_mode,
            ),
          ),
        ],
      ),

      // 2. MAIN SCREEN BODY (switches based on `_selectedBottomTab` state)
      body: _selectedBottomTab == 0
          ? _buildCurriculumTab(completedCount)
          : const InteractiveSandboxScreen(),

      // 3. FLOATING ACTION BUTTON (only shown on the Curriculum tab)
      floatingActionButton: _selectedBottomTab == 0
          ? FloatingActionButton.extended(
              onPressed: _showAddConceptDialog,
              icon: const Icon(Icons.add),
              label: const Text('Add Note'),
            )
          : null,

      // 4. BOTTOM NAVIGATION BAR
      bottomNavigationBar: NavigationBar(
        selectedIndex: _selectedBottomTab,
        onDestinationSelected: (newIndex) {
          // Switching tabs is just updating an int inside setState()!
          setState(() {
            _selectedBottomTab = newIndex;
          });
        },
        destinations: const [
          NavigationDestination(
            icon: Icon(Icons.menu_book_outlined),
            selectedIcon: Icon(Icons.menu_book),
            label: '10 Core Concepts',
          ),
          NavigationDestination(
            icon: Icon(Icons.science_outlined),
            selectedIcon: Icon(Icons.science),
            label: 'Live State Sandbox',
          ),
        ],
      ),
    );
  }

  /// Helper method that builds the Curriculum list view
  Widget _buildCurriculumTab(int completedCount) {
    final visibleTasks = _filteredTasks;

    return Column(
      children: [
        // Top Progress & Day Filter Banner
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 12, 16, 4),
          child: Row(
            children: [
              Expanded(
                child: Text(
                  'Progress: $completedCount / ${_tasks.length} mastered',
                  style: Theme.of(context).textTheme.titleSmall,
                ),
              ),
              // Filter Chips using `setState()` to filter by Day 1 or Day 2
              ChoiceChip(
                label: const Text('All'),
                selected: _dayFilter == null,
                onSelected: (_) => setState(() => _dayFilter = null),
              ),
              const SizedBox(width: 6),
              ChoiceChip(
                label: const Text('Day 1'),
                selected: _dayFilter == 1,
                onSelected: (_) => setState(() => _dayFilter = 1),
              ),
              const SizedBox(width: 6),
              ChoiceChip(
                label: const Text('Day 2'),
                selected: _dayFilter == 2,
                onSelected: (_) => setState(() => _dayFilter = 2),
              ),
            ],
          ),
        ),

        // Scrollable List of StatelessConceptCards
        Expanded(
          child: ListView.builder(
            padding: const EdgeInsets.only(bottom: 88),
            itemCount: visibleTasks.length,
            itemBuilder: (context, index) {
              final task = visibleTasks[index];
              // Look how clean this is: HomeScreen (StatefulWidget) owns the state,
              // and renders each item using StatelessConceptCard (StatelessWidget).
              return StatelessConceptCard(
                key: ValueKey(task.id),
                task: task,
                onToggleCompleted: () => _toggleTask(task.id),
                onDelete: () => _deleteTask(task.id),
              );
            },
          ),
        ),
      ],
    );
  }
}
