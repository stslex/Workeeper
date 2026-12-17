# wear-sync Specification

## Purpose

Refresh watch state without concurrent writes, unbounded retries or workout data in change notifications.

## Requirements

### Requirement: Pairing

Watch requests SHALL prefer nearby reachable phones with a stable smallest-node-ID tie break and allow at most one in flight.

#### Scenario: Concurrent refresh

- **WHEN** refresh arrives while a command is executing
- **THEN** it cannot displace the active command

#### Scenario: Wrong correlation

- **WHEN** an unrelated response arrives
- **THEN** it does not satisfy the outstanding request

### Requirement: Retry budget

Requests SHALL have a ten-second timeout. A timed-out command SHALL allow one user-initiated retry within its authority window.

#### Scenario: User retry

- **WHEN** the user retries after the first timeout
- **THEN** the watch preserves the command ID but sends a fresh correlation ID

#### Scenario: Repeated timeout

- **WHEN** neither attempt receives a response
- **THEN** the watch abandons the request and triggers a refresh without a third command attempt

#### Scenario: Decode failure

- **WHEN** the reply is undecodable
- **THEN** the command closes without a blind retry

### Requirement: Change signals

Phone changes SHALL signal refresh on /workeeper/wear/v1/changed without including workout content.

#### Scenario: Signal delivery

- **WHEN** a watch receives the signal
- **THEN** the signal cannot update a set or grant authority on its own

### Requirement: Refresh limits

The watch SHALL limit automatic refreshes to six per minute and treat explicit user requests and phone change signals separately.

#### Scenario: Budget spent

- **WHEN** the automatic refresh allowance is exhausted
- **THEN** a user refresh can still request a handshake

#### Scenario: Change burst

- **WHEN** ten phone change requests have used all immediately available tokens
- **THEN** unless another handshake serves the change, the next pending signal waits until ten seconds after the first token was spent

### Requirement: Change recipients

The phone SHALL omit watches known to hold the current session and revision when signaling reachable peers.

#### Scenario: Two paired watches

- **WHEN** one watch received its accepted write and the other holds an older workout revision
- **THEN** the older watch receives a refresh signal and the current watch receives no echo
