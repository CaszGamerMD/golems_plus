# Full original HAND endurance test

Uses the real original Litematica source (SHA-256 97638393d33ae4ba8c80ed3b59d2f9be2eabc8e79050ec01ad65771cabb54487).
The source is not included because the repository is public.

- 327,441 occupied cells; 256,584 from farmland layer 57 upward.
- 8 builders, creative depot, 1,000 requested TPS, actual TPS measured.
- No pauses or intermediate size cap; 12,000 stagnant ticks or 4 hours maximum.
- Natural growth, unavailable mod blocks, crops and air follow the existing planner policies.
- Any unsupported obtainable material excluded solely for the test is listed, counted, and prevents a PASS of the complete original structure.
- The original problematic button is still required.
- World setup uses a flat artificial foundation, not the actual basement.

## Run on GitHub
If you intend to publish the source, add the original file as `test-fixtures/hand.litematic`. The push triggers the full workflow automatically. The original file will be publicly accessible if added to this public repo.

## Run locally without publishing
Use Java 25 and Gradle 9.7.0. Set HAND_SCHEMATIC to the absolute file path. In a disposable checkout, isolate the GameTest by setting the fabric-gametest entrypoints in src/gametest/resources/fabric.mod.json to com.caszgamermd.golemsplus.builder.BuilderHandFullGameTest, then run gradle --no-daemon runGameTest. Logs contain [HAND FULL IMPORT], [HAND FULL PROGRESS], and [HAND FULL RESULT].
