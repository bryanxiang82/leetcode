// ============================================================================
// DAY 1, LESSON 3: STATELESSWIDGET, WIDGET TREES, AND BUILD()
// File: lib/widgets/stateless_concept_card.dart
// ============================================================================
// Key Question: When do I use a `StatelessWidget` instead of a `StatefulWidget`?
// Answer:
//   When the widget only renders data given to it by its parent (via `final`
//   constructor fields) and delegates user actions back up to the parent via
//   callbacks (`VoidCallback`, `ValueChanged<bool?>`).
//
// Why is `StatelessWidget` important?
//   90% of reusable UI components (cards, buttons, headers, badges, list rows)
//   should be `StatelessWidget`s! They are lightweight, easy to test, and
//   predictable because UI = f(props).
// ============================================================================

import 'package:flutter/material.dart';
import '../models/study_task.dart';

class StatelessConceptCard extends StatelessWidget {
  // All fields in a StatelessWidget MUST be `final` (immutable).
  final StudyTask task;
  final VoidCallback onToggleCompleted;
  final VoidCallback onDelete;

  // `super.key` helps Flutter identify which widget is which when reordering lists.
  // Adding `const` allows Flutter to cache widget instances when nothing changes.
  const StatelessConceptCard({
    super.key,
    required this.task,
    required this.onToggleCompleted,
    required this.onDelete,
  });

  // ==========================================================================
  // CONCEPT: build(BuildContext context)
  // ==========================================================================
  // - Flutter calls `build()` whenever this widget is inserted into the tree
  //   or when its parent rebuilds with a new `StudyTask`.
  // - `BuildContext` is a handle to this widget's location in the Widget Tree.
  //   We use `Theme.of(context)` below to look up the nearest `MaterialApp` theme!
  // - Rule of thumb: NEVER do slow network/database calls inside `build()`,
  //   because `build()` can run 60 times a second during animations.
  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final textTheme = Theme.of(context).textTheme;

    // ========================================================================
    // CONCEPT: Composing Material Design & Layout Widgets
    // ========================================================================
    // Notice how Flutter doesn't use HTML + CSS files.
    // Instead, styling and layout are just Widgets wrapping other Widgets:
    //   Card -> Padding -> Column -> [Row, SizedBox, Text, Container]
    return Card(
      margin: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
      elevation: task.isCompleted ? 0 : 2,
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          // Align children to the left edge of the column
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            // 1. Header Row: Checkbox + Title + Day Badge + Delete Button
            Row(
              children: [
                Checkbox(
                  value: task.isCompleted,
                  onChanged: (_) => onToggleCompleted(),
                ),
                // `Expanded` tells the Text widget to take all remaining horizontal
                // space in the Row so long titles wrap gracefully instead of overflowing.
                Expanded(
                  child: Text(
                    task.title,
                    style: textTheme.titleMedium?.copyWith(
                      fontWeight: FontWeight.bold,
                      decoration: task.isCompleted
                          ? TextDecoration.lineThrough
                          : TextDecoration.none,
                    ),
                  ),
                ),
                Chip(
                  label: Text('Day ${task.topic.day}'),
                  visualDensity: VisualDensity.compact,
                  backgroundColor: task.topic.day == 1
                      ? colorScheme.primaryContainer
                      : colorScheme.tertiaryContainer,
                ),
                IconButton(
                  tooltip: 'Remove item',
                  icon: const Icon(Icons.delete_outline, size: 20),
                  onPressed: onDelete,
                ),
              ],
            ),

            const SizedBox(height: 8),

            // 2. Concept Explanation Text
            Text(
              task.conceptSummary,
              style: textTheme.bodyMedium,
            ),

            const SizedBox(height: 12),

            // 3. Code Snippet Preview Box using `Container`
            Container(
              width: double.infinity,
              padding: const EdgeInsets.all(12),
              decoration: BoxDecoration(
                color: colorScheme.surfaceContainerHighest,
                borderRadius: BorderRadius.circular(8),
              ),
              child: Text(
                task.codeSnippet,
                style: const TextStyle(
                  fontFamily: 'monospace',
                  fontSize: 12.5,
                ),
              ),
            ),

            // 4. Optional User Note (Dart collection-if inside a Widget list!)
            // In Dart, you can put `if (condition) Widget(...)` directly inside `children: [...]`.
            if (task.userNote != null && task.userNote!.isNotEmpty) ...[
              const SizedBox(height: 10),
              Row(
                children: [
                  Icon(Icons.lightbulb_outline,
                      size: 16, color: colorScheme.primary),
                  const SizedBox(width: 6),
                  Expanded(
                    child: Text(
                      'Tip: ${task.userNote}',
                      style: textTheme.bodySmall?.copyWith(
                        fontStyle: FontStyle.italic,
                        color: colorScheme.primary,
                      ),
                    ),
                  ),
                ],
              ),
            ],
          ],
        ),
      ),
    );
  }
}
