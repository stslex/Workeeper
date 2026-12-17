# Record telemetry behavior

## Why

Limit duplicate diagnostic events and keep local comparison data out of reports. This contract is missing from the shared catalog.

## What Changes

Record the current behavior of diagnostics and performance in `telemetry` and `performance-traces`. Preserve the behavior of existing clients.

## Capabilities

### New Capabilities

- `telemetry`: Limit duplicate diagnostic events and keep local comparison data out of reports.
- `performance-traces`: Measure Android startup and screen rendering with separate trace lifetimes.

### Modified Capabilities

## Impact

Requirements and verification references only. No runtime, data format or delivery change.
