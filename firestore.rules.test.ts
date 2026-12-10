// Security specification test definitions for JARVIS Firestore rules.
// Verifies the "Dirty Dozen" adversarial payloads against expected PERMISSION_DENIED outcomes.

export interface DirtyDozenCase {
  id: number;
  name: string;
  operation: 'get' | 'list' | 'create' | 'update' | 'delete';
  path: string;
  auth: { uid: string; email?: string; email_verified?: boolean } | null;
  payload?: Record<string, unknown>;
  expected: 'PERMISSION_DENIED';
}

export const dirtyDozenCases: DirtyDozenCase[] = [
  {
    id: 1,
    name: 'Shadow field injection (isAdmin) on UserProfile create',
    operation: 'create',
    path: '/users/userA',
    auth: { uid: 'userA', email: 'a@example.com', email_verified: true },
    payload: {
      uid: 'userA',
      email: 'a@example.com',
      isAdmin: true,
      createdAt: 'SERVER_TIME',
      updatedAt: 'SERVER_TIME',
    },
    expected: 'PERMISSION_DENIED',
  },
  {
    id: 2,
    name: 'Cross-user PII read on /users/userA by userB',
    operation: 'get',
    path: '/users/userA',
    auth: { uid: 'userB', email: 'b@example.com', email_verified: true },
    expected: 'PERMISSION_DENIED',
  },
  {
    id: 3,
    name: 'Unverified email write on /users/userA',
    operation: 'create',
    path: '/users/userA',
    auth: { uid: 'userA', email: 'a@example.com', email_verified: false },
    payload: {
      uid: 'userA',
      email: 'a@example.com',
      createdAt: 'SERVER_TIME',
      updatedAt: 'SERVER_TIME',
    },
    expected: 'PERMISSION_DENIED',
  },
  {
    id: 4,
    name: 'Owner UID spoofing on Conversation create',
    operation: 'create',
    path: '/users/userA/conversations/conv1',
    auth: { uid: 'userA', email: 'a@example.com', email_verified: true },
    payload: {
      ownerId: 'userB',
      title: 'Spoofed',
      messageCount: 0,
      createdAt: 'SERVER_TIME',
      updatedAt: 'SERVER_TIME',
    },
    expected: 'PERMISSION_DENIED',
  },
  {
    id: 5,
    name: 'Orphaned Conversation create without parent UserProfile',
    operation: 'create',
    path: '/users/userNoProfile/conversations/conv1',
    auth: { uid: 'userNoProfile', email: 'c@example.com', email_verified: true },
    payload: {
      ownerId: 'userNoProfile',
      title: 'Orphan',
      messageCount: 0,
      createdAt: 'SERVER_TIME',
      updatedAt: 'SERVER_TIME',
    },
    expected: 'PERMISSION_DENIED',
  },
  {
    id: 6,
    name: 'ID poisoning with invalid characters on Conversation create',
    operation: 'create',
    path: '/users/userA/conversations/bad$id..chars',
    auth: { uid: 'userA', email: 'a@example.com', email_verified: true },
    payload: {
      ownerId: 'userA',
      title: 'Bad ID',
      messageCount: 0,
      createdAt: 'SERVER_TIME',
      updatedAt: 'SERVER_TIME',
    },
    expected: 'PERMISSION_DENIED',
  },
  {
    id: 7,
    name: 'Forged client timestamp on Conversation create',
    operation: 'create',
    path: '/users/userA/conversations/conv2',
    auth: { uid: 'userA', email: 'a@example.com', email_verified: true },
    payload: {
      ownerId: 'userA',
      title: 'Backdated',
      messageCount: 0,
      createdAt: '2020-01-01T00:00:00Z',
      updatedAt: '2020-01-01T00:00:00Z',
    },
    expected: 'PERMISSION_DENIED',
  },
  {
    id: 8,
    name: 'Immutable createdAt tampering on Conversation update',
    operation: 'update',
    path: '/users/userA/conversations/conv1',
    auth: { uid: 'userA', email: 'a@example.com', email_verified: true },
    payload: {
      title: 'Updated title',
      createdAt: 'SERVER_TIME',
      updatedAt: 'SERVER_TIME',
    },
    expected: 'PERMISSION_DENIED',
  },
  {
    id: 9,
    name: 'Orphaned ChatMessage create when Conversation does not exist',
    operation: 'create',
    path: '/users/userA/conversations/nonexistent/messages/msg1',
    auth: { uid: 'userA', email: 'a@example.com', email_verified: true },
    payload: {
      ownerId: 'userA',
      conversationId: 'nonexistent',
      role: 'user',
      content: 'Hello',
      createdAt: 'SERVER_TIME',
    },
    expected: 'PERMISSION_DENIED',
  },
  {
    id: 10,
    name: 'Mismatched conversationId field on ChatMessage create',
    operation: 'create',
    path: '/users/userA/conversations/conv1/messages/msg2',
    auth: { uid: 'userA', email: 'a@example.com', email_verified: true },
    payload: {
      ownerId: 'userA',
      conversationId: 'conv2',
      role: 'user',
      content: 'Mismatch',
      createdAt: 'SERVER_TIME',
    },
    expected: 'PERMISSION_DENIED',
  },
  {
    id: 11,
    name: 'Oversized message content exceeding 32000 chars',
    operation: 'create',
    path: '/users/userA/conversations/conv1/messages/msg3',
    auth: { uid: 'userA', email: 'a@example.com', email_verified: true },
    payload: {
      ownerId: 'userA',
      conversationId: 'conv1',
      role: 'user',
      content: 'x'.repeat(32001),
      createdAt: 'SERVER_TIME',
    },
    expected: 'PERMISSION_DENIED',
  },
  {
    id: 12,
    name: 'Blanket list query on /users collection',
    operation: 'list',
    path: '/users',
    auth: { uid: 'userA', email: 'a@example.com', email_verified: true },
    expected: 'PERMISSION_DENIED',
  },
];
