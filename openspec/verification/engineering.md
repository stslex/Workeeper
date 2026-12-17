# Engineering and delivery

[How to read the evidence](README.md) · [Contract index](../coverage.md)

## [feature-boundaries](../specs/feature-boundaries/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Composite operation | Partial | [ExerciseInteractorImplTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/domain/ExerciseInteractorImplTest.kt) `archive returns Blocked when active trainings exist` | An archive call reaches its use case and returns a domain result, but there is no general check for new multi-step branches. |
| Data import | Partial | [UiLayerNoDataRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/UiLayerNoDataRuleTest.kt) `flags core data model import in commonMain feature ui` | The rule flags a DataModel in a UI screen, but the nested mapper path is untested. |
| Domain import | Partial | [DomainLayerPurityRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/DomainLayerPurityRuleTest.kt) `flags android import in domain mapper (mapper exemption is data-only)` | The fixture rejects android.content.Context but does not import an Android resource class. |
| Provider contracts | Automated | [DomainLayerPurityRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/DomainLayerPurityRuleTest.kt) `allows api submodule import from feature domain interactor` | The backup API model is accepted with zero findings. |

## [navigation-ownership](../specs/navigation-ownership/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Destination request | Partial | [NavigationHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/NavigationHandlerTest.kt) `OpenImageViewer carries the model arg and the caller's own capability` | The test checks the typed image route but does not check retained UI references. |
| Recreation | Automated | [ScreenSerializationTest.kt](../../core/ui/navigation/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/navigation/ScreenSerializationTest.kt) `every concrete Screen leaf round-trips through the production registry` | Polymorphic decoding must reproduce every sampled route and its arguments. |
| Typed return | Automated | [CommonHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/CommonHandlerTest.kt) `a REPLACE request reopens the image source picker` | The handler maps a received replacement verb to one edit action. |

## [mvi-lifecycle](../specs/mvi-lifecycle/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| After disposal | Automated | [StoreGenerationJoinTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreGenerationJoinTest.kt) `actionsAfterDisposalAreRejected` | The handled action count stays unchanged when an action arrives after disposal. |
| Repeated disposal | Partial | [StoreGenerationJoinTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreGenerationJoinTest.kt) `onClearedDisposesTheStoreExactlyOnce` | The test covers clearance followed by disposal but not the opposite order. |
| Generation retirement | Automated | [StoreGenerationJoinTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreGenerationJoinTest.kt) `aStoreJobStartedViaLaunchDefaultIsJoinedByTheGenerationLifetime` | A delayed finalizer must finish before the generation join returns. |
| Local jobs | Automated | [StoreGenerationJoinTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreGenerationJoinTest.kt) `ordinaryDisposalCancelsStoreJobsWithoutEndingTheGeneration` | Checks both the retired Store and live generation. |

## [screen-state](../specs/screen-state/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Switch dialogs | Partial | [ClickHandlerTest.kt](../../feature/exercise/src/commonTest/kotlin/io/github/stslex/workeeper/feature/exercise/ui/mvi/handler/ClickHandlerTest.kt) `OnPermanentDeleteMenuClick swaps the sheet for the confirm dialog` | The final state has a hidden sheet and a visible confirmation, but intermediate emissions are not inspected. |
| New collector | Automated | [StoreEventPressureTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreEventPressureTest.kt) `newCollectorReceivesOnlyEventsSentAfterSubscription` | Emits before and after subscription and asserts the exact sequence delivered to the collector. |
| Full buffer | Automated | [StoreEventPressureTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreEventPressureTest.kt) `everyEventSubmittedUnderBufferPressureIsObservedExactlyOnce` | After a stalled collector resumes it must observe every submitted event once. |

## [dependency-injection](../specs/dependency-injection/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Separate destinations | Partial | [FeatureGraphOwnershipIosTest.kt](../../app/ios/src/iosTest/kotlin/io/github/stslex/workeeper/app/ios/FeatureGraphOwnershipIosTest.kt) `allThirteenProductionFeaturesRetainTheirSuppliedFactoryStore` | Each factory receives its expected route, but concurrent entries of one feature do not have their handler identities compared. |
| Accidental singleton | Automated | [MetroScopeRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/MetroScopeRuleTest.kt) `Metro Handler scoped to AppScope is flagged (soundness guard reads the scope arg)` | An injected click handler with application scope must generate a finding. |
| Recomposition | Automated | [StoreProcessorSceneIosTest.kt](../../core/ui/mvi/src/iosTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreProcessorSceneIosTest.kt) `productionProcessorRetainsOneStoreAndDrivesTheRenderSeam` | Repeated recompositions reuse the identical Store and invoke its factory once. |
| Entry disposal | Automated | [StoreGenerationJoinTest.kt](../../core/ui/mvi/src/commonTest/kotlin/io/github/stslex/workeeper/core/ui/mvi/StoreGenerationJoinTest.kt) `onClearedDisposesTheStoreExactlyOnce` | Clearing the ViewModel cancels Store jobs and leaves the generation active. |
| Second graph | Automated | [AppGraphIdentityTest.kt](../../app/app/src/test/kotlin/io/github/stslex/workeeper/di/AppGraphIdentityTest.kt) `separate graphs own separate instances - ownership is per-graph not global` | Compares identity across independently built graphs. |

## [kmp-targets](../specs/kmp-targets/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Missing target | Automated | [VerifyKmpNativeTargets.kt](../../build-logic/convention/src/main/kotlin/VerifyKmpNativeTargets.kt) `fun verify()` | The verifier requires exact nonempty equality between required and configured Native targets. |
| Platform seam | Partial | [NoActualForExpectSuppressionRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/NoActualForExpectSuppressionRuleTest.kt) `flags @Suppress NO_ACTUAL_FOR_EXPECT on a declaration` | The rule prevents suppressing a missing actual but does not compile a negative fixture for each platform. |
| Default method | Automated | [ScreenSerializationTest.kt](../../core/ui/navigation/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/navigation/ScreenSerializationTest.kt) `every concrete Screen leaf round-trips through the production registry` | Reflection requires Java default methods and rejects generated DefaultImpls classes. |
| Detached alias | Automated | [KmpNativeTargetsTest.kt](../../build-logic/convention/src/test/kotlin/KmpNativeTargetsTest.kt) `existingAliasWithoutItsTestDependencyFails` | Removing the host dependency fails verification with the expected alias diagnostic. |
| Screenshot alias | Automated | [KmpNativeTargetsTest.kt](../../build-logic/convention/src/test/kotlin/KmpNativeTargetsTest.kt) `composeWithoutPaparazziNeedsOnlyTheStandardAliases` | The Compose fixture verifies normal task dependencies without Paparazzi or either screenshot alias. |
| Unexpected target | Automated | [KmpNativeTargetsTest.kt](../../build-logic/convention/src/test/kotlin/KmpNativeTargetsTest.kt) `extraConfiguredTargetFailsThePolicyCheck` | The convention fixture adds an unapproved target. |

## [kmp-ownership](../specs/kmp-ownership/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Orphan file | Automated | [KmpNativeTargetsTest.kt](../../build-logic/convention/src/test/kotlin/KmpNativeTargetsTest.kt) `orphanedTrackedKotlinFailsSourceOwnership` | A tracked file under a misspelled source root fails the ownership task. |
| Narrowed dependency | Automated | [KmpNativeTargetsTest.kt](../../build-logic/convention/src/test/kotlin/KmpNativeTargetsTest.kt) `requiredApiEdgeDoesNotAcceptAnImplementationDeclaration` | The fixture requires an API edge and fails when given only an implementation edge. |
| Resource moved | Automated | [VerifyKmpResourceContracts.kt](../../build-logic/convention/src/main/kotlin/VerifyKmpResourceContracts.kt) `fun verify()` | For protected catalogs the verifier compares each module with its declared keys and rejects foreign owners. |
| Changed placeholder | Automated | [KmpResourceContractsTest.kt](../../build-logic/convention/src/test/kotlin/KmpResourceContractsTest.kt) `changedCopyOrPlaceholderFailsAndRestorationPasses` | Verifies failure on edited content and success after restoration. |
| Changed protected image | Automated | [KmpResourceContractsTest.kt](../../build-logic/convention/src/test/kotlin/KmpResourceContractsTest.kt) `protectedPngBytesAndMembershipFailOnEachChange` | Exercises byte edits and changes in file membership. |

## [design-system](../specs/design-system/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Theme change | Automated | [ContrastGateTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/theme/contrast/ContrastGateTest.kt) `every_declared_pair_meets_its_threshold` | Each declared pair is composited and measured in both palettes. |
| Transparent endpoint | Automated | [FadeOutTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/theme/FadeOutTest.kt) `fadedOut keeps the colour and drops the alpha` | The test compares all three original channels and requires zero alpha. |
| Transition | Automated | [ContinuityMotionTest.kt](../../core/ui/kit/src/androidHostTest/kotlin/io/github/stslex/workeeper/core/ui/kit/theme/ContinuityMotionTest.kt) `neither curve leaves the unit interval, so no mid-frame lies outside the endpoints` | Both curves stay bounded and a companion test in this class checks zero delay for each. |
| Exercise thumbnail | Partial | [ExerciseFeatureSceneIosTest.kt](../../feature/exercise/src/iosTest/kotlin/io/github/stslex/workeeper/feature/exercise/ExerciseFeatureSceneIosTest.kt) `resourcesDetailEditorSheetsAndActionsRenderAndDispatch` | The scene checks the open and add photo action labels but does not assert the button role. |

## [android-build](../specs/android-build/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Matched pair | Automated | [assert_android_apks.py](../../.github/scripts/assert_android_apks.py) `def main():` | Checks both development debug APKs for the expected development package and distinct phone and watch roles. |
| Store release | Automated | [assert_play_bundle.py](../../.github/scripts/assert_play_bundle.py) `def check_manifest(` | The bundle verifier checks the production package and distinct phone and watch manifest properties. |
| Boundary | Automated | [ConfigureWearApplication.kt](../../build-logic/convention/src/main/kotlin/io/github/stslex/workeeper/ConfigureWearApplication.kt) `private fun wearVersionCode(` | The configuration guard requires the phone code to be strictly below the reserved Wear offset. |
| Shipping measurement | Partial | [AGENTS.md](../../AGENTS.md) `:app:dev:installRelease` | The manual comparison specifies a release build but no check rejects a debug-only timing claim. |
| Standalone watch | Automated | [assert_play_bundle.py](../../.github/scripts/assert_play_bundle.py) `standalone == ["false"]` | The manifest check requires exactly one false value. |
| Advertising collection | Automated | [assert_play_bundle.py](../../.github/scripts/assert_play_bundle.py) `not any(declared.values()) and collection == ["false"]` | The privacy assertion evaluates both conditions for each role. |

## [static-analysis](../specs/static-analysis/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Rename only | Automated | [test_contributor_workflow.py](../../.github/scripts/test_contributor_workflow.py) `test_rename_only_runs_detekt_once` | An isolated staged Kotlin rename invokes the real hook and records only one Gradle call for Detekt. |
| Documentation only | Automated | [test_contributor_workflow.py](../../.github/scripts/test_contributor_workflow.py) `test_documentation_only_skips_gradle_even_with_unstaged_kotlin` | The hook succeeds without Gradle when only Markdown is staged and Kotlin edits are unstaged. |
| Correction | Partial | [AGENTS.md](../../AGENTS.md) `./gradlew detekt --auto-correct --no-configuration-cache` | The documented invocation sets both flags but no fixture verifies that an eligible violation is rewritten. |
| CI | Automated | [test_contributor_workflow.py](../../.github/scripts/test_contributor_workflow.py) `test_pr_static_job_runs_both_analyzers_unconditionally` | Checks that the unified PR workflow requires separate unconditional Detekt and Android Lint steps. |
| Constructor exception | Automated | [MviHandlerConstructorRuleNavigationTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/MviHandlerConstructorRuleNavigationTest.kt) `Variant NavigationHandler name does NOT inherit the exemption` | A SettingsNavigationHandler without injection must yield a finding. |
| Wrong layer | Automated | [WearDataLayerApiRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/WearDataLayerApiRuleTest.kt) `flags the fully qualified call that ForbiddenImport cannot see` | A fully qualified Data Layer call from a tile produces one finding. |
| Wrapped collection | Automated | [PagingCollectionRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/PagingCollectionRuleTest.kt) `flagsTheWrappedShapeToo` | The rule still flags direct paging collection when remember wraps its input. |
| Localized label | Automated | [NumericFontFamilyOnLocalizedTextRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/NumericFontFamilyOnLocalizedTextRuleTest.kt) `stringResource rendered in a numeric style is flagged` | The localized text fixture must produce a numeric typography violation. |
| Substituted preview | Automated | [KmpPreviewContractsTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/KmpPreviewContractsTest.kt) `subject substitution missing subject and wrong theme fail the expected contract` | Compares the extracted preview subject with the expected subject. |
| Local theme substitute | Automated | [KmpPreviewContractsTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/KmpPreviewContractsTest.kt) `fake local AppTheme cannot satisfy real theme scope` | A same-name declaration cannot bypass the check. |

## [test-evidence](../specs/test-evidence/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Cached result | Partial | [mutation_harness.py](../../documentation/mockups/mutation_harness.py) `def _reused_outputs(` | The harness rejects reuse of the selected task but does not check the full Gradle summary. |
| Stale report | Automated | [JUnitIdentityVerifierTest.kt](../../build-logic/convention/src/test/kotlin/JUnitIdentityVerifierTest.kt) `floorModeIgnoresStaleFilesAndEnforcesFloorOnFreshOnly` | Stale XML is excluded and cannot fill a shortage of fresh cases. |
| Below floor | Automated | [JUnitIdentityVerifier.kt](../../build-logic/convention/src/main/kotlin/io/github/stslex/workeeper/JUnitIdentityVerifier.kt) `private fun validateParsedResults(` | The verifier rejects counts below either configured host minimum after freshness filtering. |
| Missing identity | Automated | [JUnitIdentityVerifierTest.kt](../../build-logic/convention/src/test/kotlin/JUnitIdentityVerifierTest.kt) `rejectsMissingExpectedIdentity` | A successful case with the wrong identity cannot satisfy a named requirement. |
| Compilation failure | Partial | [mutation_harness.py](../../documentation/mockups/mutation_harness.py) `def case(` | A compiler error yields INVALID after text restoration, but the harness does not compare the original bytes. |

## [platform-verification](../specs/platform-verification/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Aliased files | Automated | [KmpDeviceBinariesTest.kt](../../build-logic/convention/src/test/kotlin/KmpDeviceBinariesTest.kt) `rejectsRepeatedPathsAndAliasesIncludingHardLinks` | The verifier rejects aliases and hard links to an already counted executable. |
| Simulator pass | Partial | [KmpNativeVerificationTest.kt](../../build-logic/convention/src/test/kotlin/KmpNativeVerificationTest.kt) `vtoolParserDistinguishesIosDeviceFromSimulator` | The parser distinguishes build platforms but cannot establish or enforce physical device acceptance. |
| Inherited marker | Automated | [InstrumentedSuiteSelectorRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/InstrumentedSuiteSelectorRuleTest.kt) `flags a test whose only suite annotation sits on an abstract base class` | The selector rejects a test relying on its abstract class marker. |
| Open test class | Automated | [InstrumentedSuiteSelectorRuleTest.kt](../../lint-rules/src/test/kotlin/io/github/stslex/workeeper/lint_rules/InstrumentedSuiteSelectorRuleTest.kt) `flags a test declared in an open class even when the class is annotated` | An open test class with a Smoke annotation still generates one finding. |
| Missing screenshot execution | Automated | [golden-gate.gradle.kts](../../gradle/golden-gate.gradle.kts) `check(executed >= images)` | The gate subtracts skipped golden cases and requires at least one execution per counted PNG in aggregate. |

## [pr-verification](../specs/pr-verification/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Missing producer | Automated | [android_build_unified.yml](../../.github/workflows/android_build_unified.yml) `jq -e '(keys ==` | The aggregate asserts the exact Linux producer keys and a successful result for every producer. |
| Swapped artifacts | Automated | [android_build_unified.yml](../../.github/workflows/android_build_unified.yml) `grep -q '^G5 FAIL' swap-control.txt` | The negative control requires the Wear bundle checked as a phone to fail with the watch feature error. |
| PR | Automated | [test_contributor_workflow.py](../../.github/scripts/test_contributor_workflow.py) `test_native_miss_builds_on_pr_without_publishing` | Evaluates the cache decisions for PR misses, verifies the build paths and checks push controls for authorized writers. |
| Direct dev PR | Automated | [test_ios_workflow.py](../../.github/scripts/test_ios_workflow.py) `test_runtime_steps_and_upload_are_full_only` | The compile-only selection includes compilation and build-for-testing while excluding simulator execution. |
| Ambiguous call | Automated | [test_ios_workflow.py](../../.github/scripts/test_ios_workflow.py) `test_only_direct_dev_pr_selects_compile_only` | Overrides, different base branches and reusable callers must select full mode. |
| Stacked PR | Partial | [shell_gate.py](../../documentation/mockups/shell_gate.py) `def check_1_root_identical(` | The check rejects undeclared token changes but does not prove that the caller supplied the stacked merge base. |
| Broken control | Automated | [mockup_gate.yml](../../.github/workflows/mockup_gate.yml) `if [ "$STATUS" -eq 0 ]` | The shell assertion fails the gate if the known negative unexpectedly exits successfully. |
| Unrelated failure | Automated | [mockup_gate.yml](../../.github/workflows/mockup_gate.yml) `grep -qF 'width=0px→0px'` | The gate requires a navigation check failure and the measured zero width. |

## [ui-verification](../specs/ui-verification/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Manual all | Partial | [test_ios_workflow.py](../../.github/scripts/test_ios_workflow.py) `test_scheduled_android_suites_keep_testing_dev` | Scheduled Android-only selection is checked but manual all is never evaluated. |
| Interrupted replacement | Automated | [test_kmp_native_replacement_trial.py](../../.github/scripts/test_kmp_native_replacement_trial.py) `test_missing_evidence_cannot_be_rebuilt_from_the_case` | Missing deployment evidence or an absent relaunch checkpoint invalidates the crash trial. |
| Device links | Automated | [VerifyKmpIosDeviceLinksTask.kt](../../build-logic/convention/src/main/kotlin/io/github/stslex/workeeper/VerifyKmpIosDeviceLinksTask.kt) `fun verify()` | The verifier inspects fresh device executables and reports only the number of verified binaries. |

## [release-branches](../specs/release-branches/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Dry run | Partial | [release-flow.md](../../documentation/release-flow.md) `the cut runs steps 1–6 on a throwaway branch` | The documented trial exercises a temporary branch but has no automated assertion that no release PR was created. |
| Normal cut | Partial | [release_bump_guard.py](../../.github/scripts/release_bump_guard.py) `def self_test()` | The fixtures verify the signed bump and parent, but do not assert the created branch or PR target. |
| Direct feature branch | Automated | [pr_guard.yml](../../.github/workflows/pr_guard.yml) `if [[ ! "$HEAD_REF" =~ ^release/release-v` | The branch guard exits with failure for source names outside the release version pattern. |
| Release integrated | Automated | [test_contributor_workflow.py](../../.github/scripts/test_contributor_workflow.py) `test_master_push_proposes_sync_into_dev` | Checks the master push trigger, checkout, synchronization commands and PR action inputs without contacting GitHub. |

## [production-delivery](../specs/production-delivery/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Moved branch | Automated | [test_deploy_retry.py](../../.github/scripts/test_deploy_retry.py) `test_guard_pins_dispatch_commit_and_rejects_moved_release_pr` | A changed PR head fails the guard and both guard calls must pass the dispatch pin. |
| Listing drift | Automated | [listing_drift.py](../../.github/scripts/listing_drift.py) `def self_test()` | A remote title different from both baseline and local values blocks publication unless overwrite is approved. |
| Build-only bypass | Automated | [test_deploy_retry.py](../../.github/scripts/test_deploy_retry.py) `test_deploy_eligibility_for_all_256_combinations` | With only the build bypassed, the sole accepted result requires both UI jobs to succeed. |
| UI bypass | Automated | [test_deploy_retry.py](../../.github/scripts/test_deploy_retry.py) `test_deploy_eligibility_for_all_256_combinations` | With only UI bypassed, deployment requires a successful build and both suites skipped. |
| Failed Wear upload | Partial | [release-flow.md](../../documentation/release-flow.md) `8.7 Phone live, Wear job failed` | Tag-based recovery is documented but no trial asserts that the phone upload is never called again. |
| Already present | Automated | [wear_track_decision.py](../../.github/scripts/wear_track_decision.py) `def self_test()` | Duplicate Wear codes yield SKIP both for a listed track and one found by direct probe. |
| Invalid track | Automated | [wear_track_decision.py](../../.github/scripts/wear_track_decision.py) `def self_test()` | Phone tracks and both public Wear tracks are rejected while a closed Wear track is accepted. |
| Tagged release | Partial | [github_release_apk.yml](../../.github/workflows/github_release_apk.yml) `if [ -z "$APK_PATH" ]` | The shell check requires a release APK but does not verify the tag trigger or GitHub attachment. |

## [change-management](../specs/change-management/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Conflicting prose | Partial | [README.md](../../openspec/README.md) `Trace disagreements through reachable code and tests` | The investigation procedure is manual and cannot detect an unresolved contradiction automatically. |
| Future behavior | Partial | [README.md](../../openspec/README.md) `Obtain maintainer approval before implementation` | Review is required by procedure but the checker does not detect premature synchronization. |
| New capability | Partial | [check_openspec.py](../../.github/scripts/check_openspec.py) `def check()` | The checker compares current specs and inventory but only baseline changes require indexed archive evidence. |
| No inventory | Automated | [check_openspec.py](../../.github/scripts/check_openspec.py) `def compare(` | The comparison rejects an empty actual inventory even if the index is also empty. |
| Missing evidence row | Automated | [test_check_openspec.py](../../.github/scripts/test_check_openspec.py) `test_missing_row` | Removes a scenario entry from a temporary matrix. |
| Duplicate evidence row | Automated | [test_check_openspec.py](../../.github/scripts/test_check_openspec.py) `test_duplicate_row` | Inserts a second entry for the same key. |
| Stale check reference | Automated | [test_check_openspec.py](../../.github/scripts/test_check_openspec.py) `test_missing_anchor` | Changes the referenced test source without changing the table. |

## [contributor-workflow](../specs/contributor-workflow/spec.md)

| Scenario | Coverage | Check or procedure | Evidence and limits |
| --- | --- | --- | --- |
| Review feedback | Partial | [AGENTS.md](../../AGENTS.md) `reproduce before acting` | Classification and reproduction are manual review steps without an automated check of thread disposition. |
| Stack changes | Partial | [AGENTS.md](../../AGENTS.md) `rebase the stack and let each gate re-run` | The procedure requires re-verification but no checker invalidates prior evidence for a moved base. |
| Stale graph | Partial | [graphify](../../.github/scripts/graphify) `usage_error()` | The wrapper rejects maintenance commands but cannot check that an agent inspected current source. |
| Copilot setup | Automated | [test_contributor_workflow.py](../../.github/scripts/test_contributor_workflow.py) `test_copilot_installs_the_contract_workflows_pinned_openspec` | Compares the exact CLI package versions in the two unconditional installation steps. |
| Automated checks | Partial | [AGENTS.md](../../AGENTS.md) `Wait for review` | Maintainer instructions require a separate review but there is no automated check of a missing approval here. |
