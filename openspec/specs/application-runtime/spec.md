# application-runtime Specification

## Purpose

Admit application work only against the serving generation and drain it before replacement.

## Requirements

### Requirement: Startup order

Android startup SHALL resolve recovery and migration admission before serving ordinary database-backed UI.

#### Scenario: Unresolved recovery

- **WHEN** a pending restore cannot be safely reconciled
- **THEN** the normal feature graph does not begin serving

#### Scenario: Healthy launch

- **WHEN** no recovery is necessary and migration succeeds
- **THEN** ordinary work can start

### Requirement: Retirement

In-process generation retirement SHALL stop new admissions, drain UI users and database leases and terminate dependent jobs before closing resources.

#### Scenario: Late callback

- **WHEN** a callback targets a retired generation
- **THEN** it cannot mutate the successor

#### Scenario: Still in use

- **WHEN** an admitted read has not finished
- **THEN** retirement cannot close its database underneath it
