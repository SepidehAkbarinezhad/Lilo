# Lilo — Project Context and Development Principles

## What Lilo is

Lilo (لیلو) is a personal organizer that brings everyday information into one calm, coherent app. The product should feel modern, warm, lightweight, and easy to use, with consistent interactions across its features.

Lilo is a published Android and iOS application. Its current features and planned work are:

- **Tasks / activities:** titles, descriptions, completion, priorities, groups, reminders, and image attachments.
- **Notes:** grouped personal notes with support for images.
- **Expenses (planned, deferred):** personal expense tracking with its own categories and relevant date selection.
- **Passwords:** organized credentials with protected password storage and device authentication for access to sensitive data.
- **Home:** an overview of the features with useful previews of recently added content and clear empty states.
- **Settings:** language, appearance, and relevant app preferences. Optional home quotes should be configurable and hideable.

Lilo is offline-first and currently stores user data locally without cloud synchronization. Portable encrypted Backup and Restore is in development, not yet a released capability. Do not introduce cloud services, AI integration, or unrelated planned features incidentally. Preserve existing user data and upgrade compatibility.

## Technology and architecture

Lilo uses Kotlin Multiplatform and Compose Multiplatform for Android and iOS. The established technology direction includes:

- Kotlin, coroutines, and Flow.
- Compose Multiplatform with Material 3.
- Clean Architecture and MVI-style unidirectional state flow.
- Koin for dependency injection.
- Room Multiplatform for structured local persistence.
- DataStore for preferences.
- Platform implementations for notifications, permissions, scheduling, and other operating-system capabilities.

Use the repository's existing dependency versions and conventions. Prefer multiplatform-compatible libraries for shared functionality. Shared Compose APIs may use the `androidx` namespace; distinguish those from Android-only APIs.

Keep reusable business logic and UI in `commonMain`. Isolate platform-specific code in the appropriate source set behind clear interfaces or `expect`/`actual` declarations. Do not replace a multiplatform picker or component with an Android-only implementation in shared code.

### Layer responsibilities

- **Domain:** business models, rules, repository contracts, and use cases where orchestration is needed. It must not depend on presentation, persistence implementations, Compose, or platform UI.
- **Data:** database entities, DAOs, mappings, repository implementations, and platform-backed services implementing domain contracts.
- **Presentation:** UI state, user actions, effects, view models, and composables. Access application data through domain contracts rather than DAOs or concrete data repositories.

Business concepts such as priority and repetition belong in domain models. Labels, icons, colors, and localized formatting belong in presentation. Resolve persisted identifiers by their explicit IDs, never by their position in a list.

Use design patterns to solve concrete problems. Prefer clear composition, dependency injection, and small focused responsibilities. Avoid speculative abstractions, unnecessary layers, and generic frameworks created for a single simple use case.

## Simplicity and change scope

- Choose the simplest correct solution and the smallest appropriate implementation boundary before editing.
- Keep investigation, code changes, verification, and reporting proportional to the requested task.
- Handle a responsibility in one appropriate place; do not distribute it across multiple screens, view models, or features when a single existing entry point is sufficient. Verify relevant entry paths before relying on a common entry point.
- Do not add redundant state, events, effects, callbacks, parameters, classes, wrappers, or generic infrastructure.
- Reuse existing mechanisms; avoid unrelated refactoring and remove obsolete code introduced by the change.
- Keep tasks incremental. Do not expand a review-only request into implementation or proceed to another milestone without approval.

## Organization and reusable components

Organize code by feature, with domain, data, and presentation responsibilities clearly separated. Put genuinely reusable UI in `core/presentation` and its component subpackages.

Follow the existing Root, Screen, and components structure: Root connects state, events, and effects; Screen renders state and assembles UI; components contain meaningful, focused UI elements. Follow the actual feature conventions rather than creating extra intermediary layers or wrappers.

### Feature package structure and model placement

- Organize each feature by layer and cohesive area of responsibility first, then by the role of its files. Keep related models, contracts, and behavior within their subsystem when it represents a distinct responsibility, such as reminders or password cryptography. Do not create a new subsystem merely to hold an individual model.
- Place general feature models in the layer's `model` package (for example, `task/domain/model` for `Task`). Place subsystem-specific models in that subsystem's own `model` package (for example, `task/domain/reminder/model` for `Reminder`, `RepeatRule`, `ReminderSoundType`, `MonthlyAnchor`, and `ReminderCalendarType`, and `password/domain/crypto/model` for `VaultSession`, `SealedPassword`, `PasswordUnlockRequest`, `UnlockResult`, and `PasswordEncryptionFormat`). Use the `model` package consistently even when an established subsystem has only one model.
- A model package is not limited to Kotlin `data class` declarations. It may include enums, value objects, model-related constants and objects, and properties or behavior intrinsic to the model. Classify files by responsibility rather than declaration type. Use meaningful class names; do not add a `Model` suffix merely to identify a model when its package already makes its role clear.
- Keep subsystem contracts and behavior within the appropriate layer and subsystem, outside its `model` package. Group subsystem-specific exceptions in an `exception` package within that subsystem (for example, `password/domain/crypto/exception`), while `VaultCrypto` belongs in `password/domain/crypto`. Keep database entities and persistence models in the data layer, repository contracts and use cases in their appropriate packages, and scheduling or recurrence algorithms outside model packages.
- Place presentation models and model-specific UI metadata or mappings in the appropriate `presentation/model` or presentation subsystem's `model` package, including localized label extensions, icon and color mappings, and other display-specific properties. Group closely related mappings in a clearly named file (for example, `ReminderUiModel.kt`). Keep domain models independent of Compose, UI resources, and presentation concerns. Do not create a new class solely to hold mappings that can be expressed with extension properties or functions.
- Do not define feature models, enums, or model-specific presentation mappings inside Screen, form, bottom sheet, dialog, or component files. Keep those files focused on UI composition, rendering, and interaction. Temporary local UI state may still be owned by the appropriate composable.
- Keep each `model` package flat by default. Avoid unnecessary nesting, generic catch-all packages, and speculative subdivisions. Use the same organization principles consistently across features and subsystems.
- Apply these conventions to new code and relevant code being modified. Do not reorganize unrelated features or perform a repository-wide package migration unless explicitly requested. Keep dedicated package reorganizations separate from functional or security changes when practical, and preserve behavior.

### Screen and form composable structure

- Keep screen-level composables readable and declarative. The main Screen or form composable should primarily assemble clearly named UI sections, rather than contain long sequences of inline or deeply nested `Column`, `Row`, and `Box` layouts.
- Extract each meaningful, logically distinct section of a screen, form, bottom sheet, or dialog into a focused composable with a descriptive name. For example, a reminder editor should assemble `ReminderDateSection`, `ReminderTimeSection`, `ReminderRepeatSection`, and `ReminderSoundSection`, with the detailed layout inside each section.
- Apply this structure when creating or modifying UI. When adding a new section, keep its implementation separate instead of growing the main composable with another inline layout block.
- Each feature must have a `components` package within its presentation layer (create it if missing when adding or organizing feature UI). Place extracted feature-specific UI sections and components in this package, in clearly named Kotlin files, even when they are used by only one screen. Group closely related components in the same file when appropriate; do not keep meaningful section implementations inline in the Screen file. Use narrower visibility where possible and `internal` for components called from other files. Place genuinely cross-feature reusable components in `core/presentation` and its component subpackages.
- Keep state ownership, form validation, and confirmation at the appropriate parent level, following the existing MVI architecture. Pass only the state and callbacks each section needs; keep child composables stateless where practical.
- Reuse existing components before creating new ones. Do not extract every individual field, text, row, or layout container into its own composable. Avoid unnecessary wrappers, files, abstractions, and excessive decomposition.
- Preserve existing UI appearance and behavior when reorganizing composables. Do not use these guidelines as a reason to refactor unrelated screens.

### Compose previews

- Every renderable Screen and every extracted UI composable component must have its own Compose Preview, including feature-specific sections, form components, bottom sheets, dialogs, and shared UI components, regardless of size or reuse. Do not skip a component preview because it is already visible in a parent screen preview.
- Keep each component preview alongside its implementation, using the project's existing preview annotations, theme wrapper, and sample data conventions. Use representative sample state and no-op callbacks; do not depend on live repositories, injected view models, or platform services. Preview the renderable UI rather than dependency-injected Roots or non-rendering orchestration functions.
- Provide at least one preview per renderable component. Add further states only when useful; follow existing theme and language preview conventions without redundant preview boilerplate. When creating or modifying UI, add or update the relevant previews within that task's scope. Do not bulk-refactor unrelated existing UI solely to enforce these rules unless explicitly requested.

### Reuse conventions

Reuse common patterns such as:

- List and form headers.
- Search and filter controls.
- Form selection rows and outlined text fields.
- Group selection and management UI.
- Date, time, reminder, and image selection components.
- Confirmation and permission dialogs.

Shared components receive values, state, feature colors, and callbacks. They should not depend on a task-specific view model, action type, or repository.

Shared UI does not require shared data. Tasks and notes may use shared groups where appropriate; expenses may have separate categories. Keep the group picker reusable regardless of its data source. Do not move domain or persistence code into `core/presentation` merely because several features reuse the UI.

## State and interactions

Follow the existing MVI-style flow: user actions reach the view model, the view model updates observable state, and composables render that state. Use immutable state models and explicit state transitions.

Separate durable UI state from one-time effects such as navigation or messages. Avoid triggering persistence, scheduling, or navigation from recomposition. Keep temporary picker edits separate from committed form values until confirmation.

Use structured concurrency, preserve cancellation, and handle failures explicitly. Keep permission and platform-service decisions outside reusable UI components.

### ViewModel state and naming

- Use `_state` for the private mutable screen state (`MutableStateFlow`) and `state` for the publicly exposed read-only state (`StateFlow`), including when public state is derived using `combine` and `stateIn`. Do not name these properties `local` or `stateValue`.
- When a ViewModel has multiple distinct state flows, use descriptive names that identify their responsibility, such as `_formState` and `formState`. Do not introduce redundant state merely to follow the naming convention.
- Use descriptive names for original model snapshots, such as `originalTask` or `originalNote`, rather than the ambiguous `original`.
- Apply these conventions to new and relevant modified ViewModels. Do not perform a repository-wide rename or refactor unless explicitly requested; preserve existing state behavior and data flow.

## Visual identity

Each feature has one recognizable accent color. Use the theme's semantic color tokens rather than scattering literal colors through components.

| Area | Semantic token | Light | Dark |
| --- | --- | --- | --- |
| Brand (deep orange) | `brand` | `#E64A19` | `#FF5722` |
| Tasks (sage) | `taskColor` | `#B9CC9D` | `#C0D2A4` |
| Notes (coral) | `noteColor` | `#E8B9A4` | `#E5BA9A` |
| Expenses (blue) | `expenseColor` | `#B4D6E0` | `#A4CED9` |
| Passwords (lavender) | `passwordColor` | `#CBB7E2` | `#D3C1E7` |

Use theme-specific variants for dark mode. Feature accents identify actions and selected states; priority colors communicate priority independently. Group chips remain neutral unless a separate category-color feature is deliberately introduced.

### General design rules

- Aim for modern, restrained, polished UI with generous but purposeful spacing.
- Use a warm, near-white light-theme background and clean surfaces. Avoid unintended purple Material defaults.
- Keep headers visually integrated with the screen. Avoid unnecessary separators and heavy shadows.
- Use consistent rounded line icons with balanced sizes and stroke weights. Subtle circular backgrounds can give action icons presence without visual noise.
- Keep equivalent icons and labels consistent in color. Avoid unexpectedly black icons or text beside softer controls.
- Use clear typography hierarchy: titles and actions should be readable and moderately emphasized without oversized, heavy text.
- Avoid excessive nested cards, borders, repeated labels such as “Change,” and unnecessary decorative elements.
- Make interactive rows visibly actionable while keeping their layout calm. Show selected values clearly rather than wasting space.
- Prefer compact dialogs with clear wording and only the actions required by the interaction (one acknowledgment action for informational notices, two actions when a choice is required). Avoid oversized decorative icons.
- Preserve touch target size, accessibility, and text contrast even when visible icons are small or delicate.

Approved screenshots are the visual reference for requested implementation work. Preserve their spacing, alignment, color relationships, and interaction intent. Do not claim an exact match when the reference is unavailable.

## Typography and localization

Support Persian RTL and English LTR throughout the app. Use start/end alignment so layouts mirror correctly; place leading icons at the start of the current reading direction.

Use localized resources for user-facing text. In Persian, use **فعالیت** for the task concept. Handle long text, locale-appropriate dates, and mixed-direction time strings deliberately.

Use Material typography roles through the project's text/theme abstractions. The preferred Persian font direction is **Vazirmatn**; verify the installed fonts before assuming it is already configured. Apply fonts centrally through typography rather than individually across screens.

## Feature interaction conventions

### Forms

- Use a consistent form header with a feature-colored text save action.
- Provide clear field labels and comfortable space between labels and fields. Avoid redundant placeholder hints.
- Align a multiline description icon with its first line rather than vertically centering it.
- Use consistent reusable selection rows for groups, reminders, and images. Keep icon and title aligned and show the current value opposite them where space allows.
- Image selection may support several images; the form can display a count without expanding into a large preview gallery.

### Lists

- Distinguish items using restrained surfaces, borders, and spacing.
- Keep task titles and completion controls prominent. Show a neutral group indicator and reminder information when applicable.
- Communicate priority separately, such as a narrow edge accent. Do not use priority color as group color.
- Keep list previews concise; the agreed task-list direction omits description text.
- Search and filters should have clear active and inactive states. Reset restores an unfiltered state.
- Completion filters represent completed and incomplete tasks; no selected status means no status restriction.

### Groups and pickers

- Keep selection, quick creation, and management clearly distinguishable.
- Group selection should not repeat a folder icon beside every group.
- Allow quick group creation inline within the picker. Confirming creation selects the new group; cancelling creation returns to the normal picker state.
- Make group management clearly clickable and accessible from the selection flow and settings where appropriate.
- Date and time controls should be reusable across features. Reminder editing may combine date, scrolling time selection, and repetition in one coherent surface.
- Keep recurrence logic in the domain/platform scheduling layers, not in the date picker. A recurring reminder does not require date-range selection.

## Engineering and collaboration

Lilo is both a real product and a project for developing strong engineering skills. Favor maintainable, idiomatic Kotlin and explain substantial architectural choices briefly.

Inspect the relevant implementation before changing it. Improve existing abstractions when useful, preserve working behavior, and avoid unrelated rewrites. Treat planned features as plans, not as already implemented capabilities.

### Code comments and documentation

- Write concise English comments or KDoc for non-obvious implementation decisions, important assumptions, and constraints, especially in security, encryption, authentication, persistence, migrations, and platform-specific code.
- Explain why the code exists, how it is intended to be used when that is not obvious, and which invariants must be preserved. For example, document that RSA wrapping-key identifiers are also the existing Keystore aliases or Keychain tags, are used for key creation and lookup, and are stored with password records to identify the key needed for decryption when multiple keys coexist. Existing identifiers must remain unchanged for compatibility with stored records.
- Do not add comments that merely repeat clear code, or require comments for every class, property, or function. Keep comments accurate, update them when behavior changes, and avoid unrelated documentation changes.

### Verification and testing

- Do not create new automated tests or add new test scenarios unless explicitly requested.
- Minimal compatibility updates to existing tests, fixtures, call sites, and test doubles are allowed when necessary to accommodate production code changes.
- Preserve existing test assertions and expected behavior unless an intentional requirement change justifies updating them. Never weaken assertions merely to make tests pass.
- Never compromise production code quality, architecture, or simplicity merely to avoid modifying existing tests.
- Implementation and new automated test development are separate tasks. Wait for the user to review and approve the implementation before writing new tests or adding new test scenarios.
- For small changes, perform only necessary, targeted verification.
- Do not run full test suites, repeated builds, or both platform builds unless explicitly requested.
- For security, encryption, authentication, persistence, and migration changes, perform necessary targeted safety checks and report any additional verification required before release.
- Do not fix unrelated test failures. Report them briefly if encountered.
- Do not claim that a test, build, or visual/device check passed unless it was actually performed.

Do not introduce data loss, weaken credential security, replace the brand asset, or change established feature colors without a clear reason and explicit agreement. Database evolution should reflect the actual release and user-data situation; an early development decision to skip a migration is not a permanent policy.

Keep responses concise. State what changed, what was checked, and any meaningful limitation. Ask questions when a material product decision is unclear; handle routine implementation choices independently.
