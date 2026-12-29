// ============================================================================
// DAY 2, LESSON 5: LIVE LAYOUT & STATE SANDBOX + YOUR 3 PRACTICE CHALLENGES
// File: lib/screens/interactive_sandbox_screen.dart
// ============================================================================
// This screen gives you an interactive visual laboratory to see:
//   1. How `setState()` updates counters and sliders in real time
//   2. How Flutter's `Row` and `MainAxisAlignment` layout system works visually
//   3. Three hands-on "YOUR TURN" mini-challenges at the bottom of this file
//      so you can practice writing Flutter code yourself!
// ============================================================================

import 'package:flutter/material.dart';

class InteractiveSandboxScreen extends StatefulWidget {
  const InteractiveSandboxScreen({super.key});

  @override
  State<InteractiveSandboxScreen> createState() =>
      _InteractiveSandboxScreenState();
}

class _InteractiveSandboxScreenState extends State<InteractiveSandboxScreen> {
  // Playground 1 State: Counter & Box Size
  int _counter = 0;
  double _boxSize = 60.0;

  // Playground 2 State: Visual Row Alignment Explorer
  MainAxisAlignment _rowAlignment = MainAxisAlignment.spaceEvenly;

  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;

    return ListView(
      padding: const EdgeInsets.all(16),
      children: [
        // ====================================================================
        // EXPERIMENT 1: Reactive UI = f(State)
        // ====================================================================
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Experiment 1: setState() & AnimatedContainer',
                  style: Theme.of(context).textTheme.titleMedium?.copyWith(
                        fontWeight: FontWeight.bold,
                      ),
                ),
                const SizedBox(height: 8),
                const Text(
                  'Every time you tap a button or drag the slider below, '
                  'setState() updates `_counter` or `_boxSize` and calls build().',
                ),
                const SizedBox(height: 16),
                Center(
                  child: AnimatedContainer(
                    duration: const Duration(milliseconds: 250),
                    width: _boxSize * 2,
                    height: _boxSize,
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                      color: _counter.isEven
                          ? colorScheme.primaryContainer
                          : colorScheme.tertiaryContainer,
                      borderRadius: BorderRadius.circular(16),
                    ),
                    child: Text(
                      'Count: $_counter',
                      style: Theme.of(context).textTheme.titleMedium?.copyWith(
                            fontWeight: FontWeight.bold,
                          ),
                    ),
                  ),
                ),
                const SizedBox(height: 12),
                Slider(
                  value: _boxSize,
                  min: 45,
                  max: 110,
                  label: 'Height: ${_boxSize.round()}px',
                  onChanged: (newSize) {
                    setState(() {
                      _boxSize = newSize;
                    });
                  },
                ),
                Row(
                  mainAxisAlignment: MainAxisAlignment.center,
                  children: [
                    OutlinedButton.icon(
                      onPressed: () => setState(() => _counter--),
                      icon: const Icon(Icons.remove),
                      label: const Text('Decrement'),
                    ),
                    const SizedBox(width: 12),
                    FilledButton.icon(
                      onPressed: () => setState(() => _counter++),
                      icon: const Icon(Icons.add),
                      label: const Text('Increment'),
                    ),
                  ],
                ),
              ],
            ),
          ),
        ),

        const SizedBox(height: 16),

        // ====================================================================
        // EXPERIMENT 2: Interactive Row Layout Visualizer
        // ====================================================================
        Card(
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Experiment 2: Row MainAxisAlignment Visualizer',
                  style: Theme.of(context).textTheme.titleMedium?.copyWith(
                        fontWeight: FontWeight.bold,
                      ),
                ),
                const SizedBox(height: 8),
                const Text(
                  'In Flutter, `Row` lays out children horizontally and `Column` '
                  'lays them out vertically. Tap an alignment below to see how `Row` positions 3 widgets:',
                ),
                const SizedBox(height: 12),
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: MainAxisAlignment.values.map((alignment) {
                    return ChoiceChip(
                      label: Text(alignment.name),
                      selected: _rowAlignment == alignment,
                      onSelected: (_) {
                        setState(() {
                          _rowAlignment = alignment;
                        });
                      },
                    );
                  }).toList(),
                ),
                const SizedBox(height: 16),
                Container(
                  height: 72,
                  padding: const EdgeInsets.symmetric(horizontal: 8),
                  decoration: BoxDecoration(
                    border: Border.all(color: colorScheme.outlineVariant),
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: Row(
                    mainAxisAlignment: _rowAlignment,
                    children: const [
                      _DemoBox(label: 'Widget 1'),
                      _DemoBox(label: 'Widget 2'),
                      _DemoBox(label: 'Widget 3'),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),

        const SizedBox(height: 16),

        // ====================================================================
        // HANDS-ON EXERCISES TO COMPLETE YOUR 2-DAY TRAINING
        // ====================================================================
        Card(
          color: colorScheme.secondaryContainer,
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Your Turn: 3 Mini-Challenges (15 mins each)',
                  style: Theme.of(context).textTheme.titleMedium?.copyWith(
                        fontWeight: FontWeight.bold,
                      ),
                ),
                const SizedBox(height: 8),
                const Text(
                  '1. [StatelessWidget] Below this class, modify `_DemoBox` to also accept an `IconData icon` parameter and render an `Icon` next to the label.\n'
                  '2. [setState()] Add a "Reset" `TextButton` in Experiment 1 above that resets `_counter = 0` and `_boxSize = 60.0` inside `setState()`.\n'
                  '3. [Scaffold & Navigation] Create a new screen widget with its own `Scaffold` and open it using `Navigator.push(context, MaterialPageRoute(builder: (_) => YourScreen()))`.',
                ),
              ],
            ),
          ),
        ),
      ],
    );
  }
}

/// A small reusable `StatelessWidget` used in Experiment 2 above.
/// Try Challenge #1 on this class!
class _DemoBox extends StatelessWidget {
  final String label;

  const _DemoBox({required this.label});

  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      decoration: BoxDecoration(
        color: colorScheme.primary,
        borderRadius: BorderRadius.circular(8),
      ),
      child: Text(
        label,
        style: TextStyle(
          color: colorScheme.onPrimary,
          fontWeight: FontWeight.w600,
        ),
      ),
    );
  }
}
