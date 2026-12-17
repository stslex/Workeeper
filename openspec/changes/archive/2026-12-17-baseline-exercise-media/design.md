# Evidence for exercise images on Android and iOS

## Context

Source snapshot `9026bab35`. The references below identify implementation and verification
surfaces for this import. Test references indicate inspected coverage, not execution results.

## Goals / Non-Goals

Cover Source choice, Replacement, Staged removal, Viewer ownership. Keep proposed extensions outside the current contract.

## Decisions

The viewer delegates changes to the editor. Removal waits for the database write, while replacement first needs a usable stored image.

## Evidence

- [feature/exercise / ClickHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandler.kt)
- [feature/exercise / ClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt)
- [feature/exercise / CommonHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/exercise/src/commonMain/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/CommonHandler.kt)
- [feature/image-viewer / ClickHandler.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/image-viewer/src/commonMain/kotlin/io/github/stslex/workeeper/feature/image_viewer/mvi/handler/ClickHandler.kt)
- [feature/image-viewer / ClickHandlerTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/image-viewer/src/commonTest/kotlin/io/github/stslex/workeeper/feature/image_viewer/mvi/handler/ClickHandlerTest.kt)
- [feature/image-viewer / ImageViewerSceneIosTest.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/feature/image-viewer/src/iosTest/kotlin/io/github/stslex/workeeper/feature/image_viewer/ImageViewerSceneIosTest.kt)
- [core/core / ImageStorageImpl.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/core/core/src/androidMain/kotlin/io/github/stslex/workeeper/core/core/images/ImageStorageImpl.kt)
- [app/ios / IosImages.kt](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/app/ios/src/iosMain/kotlin/io/github/stslex/workeeper/app/ios/IosImages.kt)
- [iosApp/Workeeper/AppleMedia.swift](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/iosApp/Workeeper/AppleMedia.swift)
- [iosApp/Workeeper/ExerciseImageFiles.swift](https://github.com/stslex/Workeeper/blob/9026bab35a8112a1ab891c4ff159e573dab9ce58/iosApp/Workeeper/ExerciseImageFiles.swift)

## Risks / Trade-offs

Simulator picker coverage does not demonstrate physical iPhone camera capture. On Android the destination can be replaced before duplicate-name rejection. Check that sequence separately before relying on preservation of the old bytes.
