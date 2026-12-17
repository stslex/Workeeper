# Spec Delta

## ADDED Requirements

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
