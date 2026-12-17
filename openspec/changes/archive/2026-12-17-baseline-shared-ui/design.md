# Evidence for shared UI behavior

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Primary destinations, Results, Priority, Ownership, Resource choice, Action feedback, Accessible controls. Keep proposed extensions outside the current contract.

## Decisions

Destination results have one consumer while recovery acknowledgements can survive process recreation. Giving these mechanisms the same lifetime would lose or repeat user choices.

## Evidence

- [app/common / AppNavigationHost.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/common/src/commonMain/kotlin/io/github/stslex/workeeper/host/AppNavigationHost.kt)
- [core/ui / Screen.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/navigation/src/commonMain/kotlin/io/github/stslex/workeeper/core/ui/navigation/Screen.kt)
- [app/app / ApplicationBottomBarTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/androidTest/kotlin/io/github/stslex/workeeper/app/ApplicationBottomBarTest.kt)
- [app/app / BackStackStateRestorationTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/app/src/androidTest/kotlin/io/github/stslex/workeeper/app/BackStackStateRestorationTest.kt)
- [feature/app-dialogs / AppDialogResolver.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/app-dialogs/impl/src/commonMain/kotlin/io/github/stslex/workeeper/feature/app_dialogs/impl/domain/AppDialogResolver.kt)
- [feature/app-dialogs / AppDialogResolverTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/app-dialogs/impl/src/commonTest/kotlin/io/github/stslex/workeeper/feature/app_dialogs/impl/domain/AppDialogResolverTest.kt)
- [feature/app-dialogs / AppDialogRepositoryTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/app-dialogs/impl/src/commonTest/kotlin/io/github/stslex/workeeper/feature/app_dialogs/impl/data/AppDialogRepositoryTest.kt)
- [feature/app-dialogs / AppDialogHostContentTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/app-dialogs/impl/src/androidDeviceTest/kotlin/io/github/stslex/workeeper/feature/app_dialogs/impl/ui/AppDialogHostContentTest.kt)
- [core/ui / StringResolver.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/kit/src/commonMain/kotlin/io/github/stslex/workeeper/core/ui/kit/strings/StringResolver.kt)
- [core/ui / ComposeStringResolverIosTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/kit/src/iosTest/kotlin/io/github/stslex/workeeper/core/ui/kit/strings/ComposeStringResolverIosTest.kt)
- [core/ui / SnackbarManagerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/snackbar/SnackbarManagerTest.kt)
- [core/ui / AccessibilitySemanticsTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/components/AccessibilitySemanticsTest.kt)
- [core/ui / AppTextField.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/ui/kit/src/commonMain/kotlin/io/github/stslex/workeeper/core/ui/kit/components/input/AppTextField.kt)

## Risks / Trade-offs

Platform back handling differs at the root. Shared navigation tests cannot establish every physical gesture or haptic effect.
