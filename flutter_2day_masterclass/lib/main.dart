// ============================================================================
// DAY 1, LESSON 2: ROOT APP & MATERIALAPP
// File: lib/main.dart
// ============================================================================
// Study Order:
//   1. `lib/models/study_task.dart`              (Dart syntax & data models)
//   2. `lib/main.dart`                           (Entry point & MaterialApp)
//   3. `lib/widgets/stateless_concept_card.dart` (StatelessWidget & build())
//   4. `lib/screens/home_screen.dart`            (StatefulWidget, State, setState(), Scaffold)
//   5. `lib/screens/interactive_sandbox_screen.dart` (Live Widget/State playground)
// ============================================================================

import 'package:flutter/material.dart';
import 'screens/home_screen.dart';

/// Every Dart & Flutter application starts at the top-level `main()` function.
/// `runApp(...)` inflates the given Widget and attaches it to the screen.
void main() {
  runApp(const FlutterMasterclassApp());
}

/// We make the root app a `StatefulWidget` here so that you can toggle between
/// Light Mode and Dark Mode from anywhere and watch `MaterialApp` rebuild!
class FlutterMasterclassApp extends StatefulWidget {
  const FlutterMasterclassApp({super.key});

  @override
  State<FlutterMasterclassApp> createState() => _FlutterMasterclassAppState();
}

class _FlutterMasterclassAppState extends State<FlutterMasterclassApp> {
  // STATE: Tracks whether the entire app uses Dark Mode or Light Mode.
  bool _isDarkMode = false;

  void _toggleTheme() {
    // Calling setState() causes Flutter to re-run `build()` below with the new themeMode.
    setState(() {
      _isDarkMode = !_isDarkMode;
    });
  }

  @override
  Widget build(BuildContext context) {
    // ========================================================================
    // CONCEPT: MaterialApp + Material Design
    // ========================================================================
    // `MaterialApp` is the root configuration widget of a Material Design app.
    // It sets up:
    //   - App-wide typography, colors, and Material 3 design tokens (`theme` / `darkTheme`)
    //   - The Navigator stack (so `Navigator.push` works on screens inside it)
    //   - The initial screen shown at launch (`home`)
    return MaterialApp(
      title: 'Flutter 2-Day Masterclass',
      debugShowCheckedModeBanner: false,
      themeMode: _isDarkMode ? ThemeMode.dark : ThemeMode.light,
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(
          seedColor: Colors.indigo,
          brightness: Brightness.light,
        ),
        useMaterial3: true,
      ),
      darkTheme: ThemeData(
        colorScheme: ColorScheme.fromSeed(
          seedColor: Colors.indigo,
          brightness: Brightness.dark,
        ),
        useMaterial3: true,
      ),
      // Pass state & callback down to our HomeScreen widget
      home: HomeScreen(
        isDarkMode: _isDarkMode,
        onToggleTheme: _toggleTheme,
      ),
    );
  }
}
