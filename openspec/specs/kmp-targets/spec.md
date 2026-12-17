# kmp-targets Specification

## Purpose

Maintain shared Kotlin code across Android and the arm64 Apple device and simulator targets.

## Requirements

### Requirement: Build targets

Migrated libraries SHALL configure Android, iosArm64 and iosSimulatorArm64 and keep platform-specific APIs outside common logic.

#### Scenario: Missing target

- **WHEN** a registered library drops its simulator target
- **THEN** verification rejects the missing target

#### Scenario: Platform seam

- **WHEN** shared code needs a platform-dependent implementation
- **THEN** the common contract has implementations on the declared platforms

### Requirement: Android binary interface

The KMP convention SHALL target JVM 21 with interface defaults in no-compatibility mode.

#### Scenario: Default method

- **WHEN** the Android interface exposes a default method
- **THEN** the convention does not generate a compatibility DefaultImpls class

### Requirement: Task compatibility

Android host and device test sources SHALL be owned by their real compilations and compatibility tasks SHALL depend on executable work.

#### Scenario: Detached alias

- **WHEN** a test alias loses its concrete dependency
- **THEN** migration verification fails

#### Scenario: Screenshot alias

- **WHEN** the Compose library has no screenshot plugin
- **THEN** screenshot compatibility tasks are not required for it

### Requirement: Native target inventory

Native target verification SHALL reject an extra configured Native target even when every required target is present.

#### Scenario: Unexpected target

- **WHEN** a checked project adds a Native target outside the declared set
- **THEN** the Native target check fails
