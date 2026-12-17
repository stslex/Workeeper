# navigation-ownership Specification

## Purpose

Keep navigation decisions in feature handlers and execute them only under the current UI owner.

## Requirements

### Requirement: Command boundary

Navigation handlers SHALL send commands through the shared navigator. Only the composition bridge SHALL execute them on the app-owned stack.

#### Scenario: Destination request

- **WHEN** a handler opens another feature
- **THEN** the handler issues a typed command without retaining the stack, Activity or Context

### Requirement: Route state

Every concrete screen SHALL participate in saved-state serialization. Result consumers SHALL pass values into the Store for interpretation.

#### Scenario: Recreation

- **WHEN** a persisted destination includes route arguments
- **THEN** deserialization restores the destination and arguments

#### Scenario: Typed return

- **WHEN** a graph receives an image request
- **THEN** the handler decides how to act on the value
