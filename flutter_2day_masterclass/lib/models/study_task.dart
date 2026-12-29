// ============================================================================
// DAY 1, LESSON 1: PURE DART CRASH COURSE
// File: lib/models/study_task.dart
// ============================================================================
// Before building UI widgets, you need 5 core Dart features used in every line
// of Flutter code:
//   1. Enums with properties
//   2. Classes with `final` fields (immutability)
//   3. Named constructor parameters (`{required this.title, this.notes}`)
//   4. Null safety (`String?` means nullable, `??` provides a fallback)
//   5. Async / Futures (`Future<List<StudyTask>>`)
// ============================================================================

/// 1. Enhanced Enum in Dart: Enums can hold fields and labels directly.
enum FlutterTopic {
  dart('Dart Language', 1),
  widgets('Widgets & Layouts', 1),
  stateless('StatelessWidget & build()', 1),
  stateful('StatefulWidget & setState()', 1),
  scaffold('MaterialApp & Scaffold', 2),
  navigation('Navigation & Async State', 2);

  final String label;
  final int day; // Day 1 or Day 2 of your study plan
  const FlutterTopic(this.label, this.day);
}

/// 2. Data Model Class
class StudyTask {
  final String id;
  final String title;
  final String conceptSummary;
  final String codeSnippet;
  final FlutterTopic topic;
  final bool isCompleted;

  // `String?` has a `?` which means it CAN be null (Dart Sound Null Safety).
  // All other fields above do NOT have `?`, so the compiler guarantees they are never null.
  final String? userNote;

  // 3. Named Parameters inside `{ ... }`:
  // Flutter widgets use named parameters everywhere so call sites read like JSON/declarative trees.
  // - `required` means caller MUST pass it.
  // - `this.isCompleted = false` provides a default value.
  // - `this.userNote` is optional and defaults to `null`.
  const StudyTask({
    required this.id,
    required this.title,
    required this.conceptSummary,
    required this.codeSnippet,
    required this.topic,
    this.isCompleted = false,
    this.userNote,
  });

  // 4. `copyWith` Pattern:
  // In Flutter, widgets and models are often immutable (`final` fields).
  // When state changes, we create a modified copy using the null-coalescing operator (`??`).
  // `isCompleted ?? this.isCompleted` means: "Use the new value if provided, otherwise keep the old one."
  StudyTask copyWith({
    String? title,
    String? conceptSummary,
    String? codeSnippet,
    FlutterTopic? topic,
    bool? isCompleted,
    String? userNote,
  }) {
    return StudyTask(
      id: id,
      title: title ?? this.title,
      conceptSummary: conceptSummary ?? this.conceptSummary,
      codeSnippet: codeSnippet ?? this.codeSnippet,
      topic: topic ?? this.topic,
      isCompleted: isCompleted ?? this.isCompleted,
      userNote: userNote ?? this.userNote,
    );
  }

  // 5. Async / Future example:
  // Simulates fetching additional curriculum tasks from a backend API.
  static Future<StudyTask> fetchBonusTaskFromServer() async {
    // `await Future.delayed(...)` pauses execution without blocking the UI thread.
    await Future.delayed(const Duration(seconds: 1));
    return const StudyTask(
      id: 'bonus-async',
      title: 'Bonus: Async UI with Future & setState()',
      conceptSummary:
          'When fetching HTTP data, store a `_isLoading` boolean in your State class. '
          'Set `_isLoading = true` in setState() before awaiting the Future, then set '
          '`_isLoading = false` inside setState() when the data arrives.',
      codeSnippet: '''Future<void> _loadData() async {
  setState(() => _isLoading = true);
  final item = await Api.fetchItem();
  setState(() {
    _items.add(item);
    _isLoading = false;
  });
}''',
      topic: FlutterTopic.navigation,
    );
  }

  /// Built-in starter curriculum covering all 10 concepts from your study list.
  static List<StudyTask> initialCurriculum() {
    return const [
      StudyTask(
        id: '1',
        title: '1. Dart & Everything is a Widget',
        conceptSummary:
            'Dart is strongly typed with type inference. In Flutter, UI layouts (Row, Column, Padding), '
            'visual elements (Text, Icon, ElevatedButton), and even app configuration are all Widgets composed into a tree.',
        codeSnippet: '''Column(
  children: [
    const Text('Hello Flutter'),
    ElevatedButton(
      onPressed: () => print('Clicked!'),
      child: const Text('Tap Me'),
    ),
  ],
)''',
        topic: FlutterTopic.dart,
        isCompleted: true,
        userNote: 'Notice how trailing commas format trees cleanly!',
      ),
      StudyTask(
        id: '2',
        title: '2. Material Design, MaterialApp & Scaffold',
        conceptSummary:
            'MaterialApp is the root widget configuring theme, title, and routes. '
            'Scaffold is the visual frame for an individual screen—giving you an AppBar, Body, FloatingActionButton, and BottomNavigationBar.',
        codeSnippet: '''MaterialApp(
  theme: ThemeData(useMaterial3: true),
  home: Scaffold(
    appBar: AppBar(title: const Text('Title')),
    body: const Center(child: Text('Body')),
    floatingActionButton: FloatingActionButton(
      onPressed: () {},
      child: const Icon(Icons.add),
    ),
  ),
)''',
        topic: FlutterTopic.scaffold,
      ),
      StudyTask(
        id: '3',
        title: '3. StatelessWidget & build()',
        conceptSummary:
            'Use StatelessWidget when a component only depends on the props passed into its constructor and never mutates its own internal data. '
            'Its build(BuildContext context) method returns the child widget tree.',
        codeSnippet: '''class GreetingBadge extends StatelessWidget {
  final String name;
  const GreetingBadge({super.key, required this.name});

  @override
  Widget build(BuildContext context) {
    return Chip(label: Text('Hello, \$name!'));
  }
}''',
        topic: FlutterTopic.stateless,
      ),
      StudyTask(
        id: '4',
        title: '4. StatefulWidget, State & setState()',
        conceptSummary:
            'Use StatefulWidget when the UI must change dynamically after being built (user clicks, timers, network responses). '
            'Mutating a variable inside setState(() { ... }) tells Flutter to re-run build() and repaint only what changed.',
        codeSnippet: '''class CounterBox extends StatefulWidget {
  const CounterBox({super.key});
  @override
  State<CounterBox> createState() => _CounterBoxState();
}

class _CounterBoxState extends State<CounterBox> {
  int _count = 0; // <-- Mutable State

  @override
  Widget build(BuildContext context) {
    return TextButton(
      onPressed: () => setState(() => _count++),
      child: Text('Count: \$_count'),
    );
  }
}''',
        topic: FlutterTopic.stateful,
      ),
    ];
  }
}
