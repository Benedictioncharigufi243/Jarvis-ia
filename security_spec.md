# JARVIS Firestore Security Specification (Phase 0 TDD)

## 1. Data Invariants
1. **Strict Ownership & PII Isolation**: A `UserProfile` at `/users/{userId}` is private PII (`email`, `displayName`) readable and writable ONLY by `request.auth.uid == userId` with a verified email (`request.auth.token.email_verified == true`). Blanket `list` on `/users` is strictly denied.
2. **Master Gate Hierarchy**:
   - A `Conversation` at `/users/{userId}/conversations/{conversationId}` cannot be created unless `/users/{userId}` already exists (`exists(...)`), `ownerId == request.auth.uid`, and `userId == request.auth.uid`.
   - A `ChatMessage` at `/users/{userId}/conversations/{conversationId}/messages/{messageId}` cannot be created unless `/users/{userId}/conversations/{conversationId}` exists (`exists(...)`), `conversationId` matches the path variable, and `ownerId == request.auth.uid`.
3. **Immutable Ownership & Timestamps**: `uid`, `ownerId`, `conversationId`, and `createdAt` are immutable after creation; `createdAt` and `updatedAt` must equal `request.time`.
4. **Strict Key & Size Enforcement**: Every document rejects unknown ("shadow") keys via `hasAll` + `hasOnly` on create and `affectedKeys().hasOnly(...)` on update, validates path IDs with `^[a-zA-Z0-9_\-]+$` (`<= 128` chars), and bounds every string (`title <= 120`, `content <= 32000`, `email <= 320`, `displayName <= 120`, `modelUsed <= 100`).
5. **Query Security**: `allow list` on conversations and messages enforces `resource.data.ownerId == request.auth.uid` as well as path ownership (`request.auth.uid == userId`).

## 2. The "Dirty Dozen" Adversarial Payloads
1. **Shadow Field Injection on User Create**: `{ "uid": "u1", "email": "a@b.com", "isAdmin": true, "createdAt": "<time>", "updatedAt": "<time>" }` -> DENIED (`hasOnly` rejects `isAdmin`).
2. **Cross-User Profile Read**: Authenticated `u2` reads `/users/u1` -> DENIED (`isOwner` fails).
3. **Unverified Email Write**: User with `email_verified: false` writes `/users/u1` -> DENIED (`isEmailVerified()` fails).
4. **UID Spoofing in Conversation Create**: `u1` creates `/users/u1/conversations/c1` with `ownerId: "u2"` -> DENIED (`ownerId == request.auth.uid` fails).
5. **Orphaned Conversation Create**: `u1` creates `/users/u1/conversations/c1` before `/users/u1` exists -> DENIED (Master Gate `exists(...)` fails).
6. **ID Poisoning**: `u1` creates `/users/u1/conversations/bad$id..1500chars` -> DENIED (`isValidId` regex/length check fails).
7. **Forged Client Timestamp**: `u1` creates conversation with `createdAt: Timestamp(2020-01-01)` -> DENIED (`createdAt == request.time` fails).
8. **Immutable `createdAt` Tampering on Update**: `u1` updates conversation `title` and also changes `createdAt` -> DENIED (`affectedKeys().hasOnly(['title', 'lastMode', 'messageCount', 'updatedAt'])` and `incoming().createdAt == existing().createdAt` fail).
9. **Orphaned Message Create**: `u1` creates `/users/u1/conversations/missingConv/messages/m1` -> DENIED (Master Gate `exists(...)` fails).
10. **Mismatched `conversationId` Field**: `u1` creates `/users/u1/conversations/c1/messages/m1` with `conversationId: "c2"` -> DENIED (`data.conversationId == conversationId` fails).
11. **Oversized Content Payload**: `u1` creates message with `content` of 40,000 characters -> DENIED (`data.content.size() <= 32000` fails).
12. **Blanket User List Scraping**: Authenticated `u1` runs `list` on `/users` -> DENIED (`allow list: if false;` on `/users`).
