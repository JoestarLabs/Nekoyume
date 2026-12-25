# Nekoyume Agent Guidelines

## Spec-Driven Development (Spec Kit)
- This project uses GitHub Spec Kit for specification-driven development.
- The project constitution at `.specify/memory/constitution.md` is non-negotiable. All proposed designs and implementations must comply with its principles.
- For new features, refactoring, or architectural changes, follow the Spec Kit workflow:
  1. Specify (`speckit-specify`) -> Clarify (`speckit-clarify`)
  2. Plan (`speckit-plan`) -> Tasks (`speckit-tasks`) -> Analyze (`speckit-analyze`)
  3. Implement (`speckit-implement`) -> Converge (`speckit-converge`)
- Avoid ad-hoc implementations without corresponding specs or tasks unless explicitly directed by the user.
- Routine bug fixes, test repairs, dependency updates, and CI/build hygiene tasks may be implemented directly via issue-linked pull requests without creating a new `specs/` feature directory; net-new product features still follow the full Spec Kit workflow.

## Testing & Quality Gates
- Verify changes using `./gradlew lintDebug` and `./gradlew testDebugUnitTest`.
- Ensure new or modified business logic is covered by unit or instrumented tests according to the constitution.

## Git Standards
- Follow Conventional Commits format (`feat:`, `fix:`, `docs:`, `chore:`, etc.) for automated releases via Release Please.

## Spec Persistence Model
- This project follows the **Immutable Historical Records** model.
- Completed feature directories under `specs/` remain immutable records of design intent, research, and decisions.
- Subsequent changes, extensions, or refactoring must be initiated as new sequential features using `speckit-specify`.
