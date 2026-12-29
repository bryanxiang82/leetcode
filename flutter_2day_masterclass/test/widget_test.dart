// ============================================================================
// BONUS: HOW FLUTTER WIDGET TESTS WORK
// File: test/widget_test.dart
// ============================================================================
// Flutter has a built-in testing framework (`flutter test`) that renders
// widgets in a headless test environment in milliseconds.
// ============================================================================

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:flutter_2day_masterclass/main.dart';

void main() {
  testWidgets('Masterclass app renders curriculum and switches to sandbox tab',
      (WidgetTester tester) async {
    // 1. Pump (render) the root MaterialApp widget
    await tester.pumpWidget(const FlutterMasterclassApp());

    // 2. Verify that our Scaffold AppBar and Day 1 lessons appear
    expect(find.text('Flutter 2-Day Masterclass'), findsOneWidget);
    expect(find.textContaining('Dart & Everything is a Widget'), findsOneWidget);

    // 3. Tap the "Live State Sandbox" tab in the BottomNavigationBar
    await tester.tap(find.byIcon(Icons.science_outlined));
    await tester.pumpAndSettle();

    // 4. Verify Experiment 1 counter starts at 0, then increments via setState()
    expect(find.text('Count: 0'), findsOneWidget);
    await tester.tap(find.text('Increment'));
    await tester.pump();
    expect(find.text('Count: 1'), findsOneWidget);
  });
}
