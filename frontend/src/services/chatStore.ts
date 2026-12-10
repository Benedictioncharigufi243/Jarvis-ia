import type { User } from 'firebase/auth';
import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  limit,
  onSnapshot,
  query,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
  where,
  writeBatch,
} from 'firebase/firestore';
import { BLUEPRINT_LIMITS, db, handleFirestoreError, OperationType } from '../firebase';

export interface ConversationSummary {
  id: string;
  title: string;
  lastMode?: 'fast' | 'advanced';
  messageCount: number;
  updatedAtMs: number;
}

export interface StoredChatMessage {
  id: string;
  role: 'user' | 'assistant';
  content: string;
  mode?: 'fast' | 'advanced';
  modelUsed?: string;
  createdAtMs: number;
}

function assertValidId(id: string, label: string): string {
  const trimmed = id.trim();
  if (
    !trimmed ||
    trimmed.length > BLUEPRINT_LIMITS.ID_MAX_LENGTH ||
    !BLUEPRINT_LIMITS.ID_PATTERN.test(trimmed)
  ) {
    throw new Error(`Identifiant ${label} invalide.`);
  }
  return trimmed;
}

function toMillis(value: unknown): number {
  if (value instanceof Timestamp) {
    return value.toMillis();
  }
  return Date.now();
}

export function createConversationId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `conv_${Date.now()}_${Math.random().toString(36).slice(2, 10)}`;
}

export async function ensureUserProfile(user: User): Promise<void> {
  const uid = assertValidId(user.uid, 'utilisateur');
  const email = (user.email || '').trim().slice(0, BLUEPRINT_LIMITS.EMAIL_MAX_LENGTH);
  if (email.length < BLUEPRINT_LIMITS.EMAIL_MIN_LENGTH) {
    throw new Error('Adresse e-mail vérifiée requise.');
  }
  const displayName = (user.displayName || '').trim().slice(0, BLUEPRINT_LIMITS.DISPLAY_NAME_MAX_LENGTH);
  const path = `users/${uid}`;
  const ref = doc(db, 'users', uid);

  let existingSnap;
  try {
    existingSnap = await getDoc(ref);
  } catch (error) {
    handleFirestoreError(error, OperationType.GET, path);
  }

  if (!existingSnap.exists()) {
    try {
      await setDoc(ref, {
        uid,
        email,
        ...(displayName ? { displayName } : {}),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    } catch (error) {
      handleFirestoreError(error, OperationType.CREATE, path);
    }
    return;
  }

  const data = existingSnap.data();
  const needsUpdate =
    data.email !== email || (displayName && data.displayName !== displayName);

  if (needsUpdate) {
    try {
      await updateDoc(ref, {
        email,
        ...(displayName ? { displayName } : {}),
        updatedAt: serverTimestamp(),
      });
    } catch (error) {
      handleFirestoreError(error, OperationType.UPDATE, path);
    }
  }
}

export function subscribeConversations(
  uid: string,
  onData: (conversations: ConversationSummary[]) => void,
  onError: (err: Error) => void,
): () => void {
  const validUid = assertValidId(uid, 'utilisateur');
  const path = `users/${validUid}/conversations`;
  const q = query(
    collection(db, 'users', validUid, 'conversations'),
    where('ownerId', '==', validUid),
    limit(50),
  );

  return onSnapshot(
    q,
    (snapshot) => {
      const items: ConversationSummary[] = snapshot.docs.map((docSnap) => {
        const data = docSnap.data();
        return {
          id: docSnap.id,
          title: typeof data.title === 'string' ? data.title : 'Conversation',
          lastMode:
            data.lastMode === 'advanced' || data.lastMode === 'fast'
              ? data.lastMode
              : undefined,
          messageCount: typeof data.messageCount === 'number' ? data.messageCount : 0,
          updatedAtMs: toMillis(data.updatedAt),
        };
      });
      items.sort((a, b) => b.updatedAtMs - a.updatedAtMs);
      onData(items);
    },
    (error) => {
      try {
        handleFirestoreError(error, OperationType.LIST, path);
      } catch (wrapped) {
        onError(wrapped instanceof Error ? wrapped : new Error(String(wrapped)));
      }
    },
  );
}

export async function loadConversationMessages(
  uid: string,
  conversationId: string,
): Promise<StoredChatMessage[]> {
  const validUid = assertValidId(uid, 'utilisateur');
  const validConvId = assertValidId(conversationId, 'conversation');
  const path = `users/${validUid}/conversations/${validConvId}/messages`;

  const q = query(
    collection(db, 'users', validUid, 'conversations', validConvId, 'messages'),
    where('ownerId', '==', validUid),
    limit(100),
  );

  try {
    const snapshot = await getDocs(q);
    const items: StoredChatMessage[] = snapshot.docs.map((docSnap) => {
      const data = docSnap.data();
      return {
        id: docSnap.id,
        role: data.role === 'assistant' ? 'assistant' : 'user',
        content: typeof data.content === 'string' ? data.content : '',
        mode:
          data.mode === 'advanced' || data.mode === 'fast' ? data.mode : undefined,
        modelUsed: typeof data.modelUsed === 'string' ? data.modelUsed : undefined,
        createdAtMs: toMillis(data.createdAt),
      };
    });

    items.sort((a, b) => {
      if (a.createdAtMs !== b.createdAtMs) {
        return a.createdAtMs - b.createdAtMs;
      }
      if (a.role !== b.role) {
        return a.role === 'user' ? -1 : 1;
      }
      return a.id.localeCompare(b.id);
    });

    return items;
  } catch (error) {
    handleFirestoreError(error, OperationType.LIST, path);
  }
}

export async function saveExchangeToFirestore(params: {
  uid: string;
  conversationId: string;
  isNewConversation: boolean;
  titleSource: string;
  userContent: string;
  assistantContent: string;
  mode: 'fast' | 'advanced';
  modelUsed: string;
  previousMessageCount: number;
}): Promise<void> {
  const validUid = assertValidId(params.uid, 'utilisateur');
  const validConvId = assertValidId(params.conversationId, 'conversation');

  const safeTitle = (params.titleSource.trim().replace(/\s+/g, ' ') || 'Nouvelle conversation').slice(
    0,
    BLUEPRINT_LIMITS.TITLE_MAX_LENGTH,
  );
  const safeUserContent = params.userContent.trim().slice(0, BLUEPRINT_LIMITS.CONTENT_MAX_LENGTH);
  const safeAssistantContent =
    (params.assistantContent.trim() || "Je n'ai pas pu produire de réponse.").slice(
      0,
      BLUEPRINT_LIMITS.CONTENT_MAX_LENGTH,
    );
  const safeModelUsed = (params.modelUsed.trim() || 'gemini-4-hydrogen').slice(
    0,
    BLUEPRINT_LIMITS.MODEL_MAX_LENGTH,
  );

  const convPath = `users/${validUid}/conversations/${validConvId}`;
  const convRef = doc(db, 'users', validUid, 'conversations', validConvId);
  const userMsgRef = doc(collection(db, 'users', validUid, 'conversations', validConvId, 'messages'));
  const assistantMsgRef = doc(
    collection(db, 'users', validUid, 'conversations', validConvId, 'messages'),
  );

  const batch = writeBatch(db);
  const nextCount = Math.min(10000, Math.max(0, params.previousMessageCount) + 2);

  if (params.isNewConversation) {
    batch.set(convRef, {
      ownerId: validUid,
      title: safeTitle,
      lastMode: params.mode,
      messageCount: nextCount,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  } else {
    batch.update(convRef, {
      lastMode: params.mode,
      messageCount: nextCount,
      updatedAt: serverTimestamp(),
    });
  }

  batch.set(userMsgRef, {
    ownerId: validUid,
    conversationId: validConvId,
    role: 'user',
    content: safeUserContent,
    createdAt: serverTimestamp(),
  });

  batch.set(assistantMsgRef, {
    ownerId: validUid,
    conversationId: validConvId,
    role: 'assistant',
    content: safeAssistantContent,
    mode: params.mode,
    modelUsed: safeModelUsed,
    createdAt: serverTimestamp(),
  });

  try {
    await batch.commit();
  } catch (error) {
    handleFirestoreError(error, OperationType.WRITE, convPath);
  }
}

export async function deleteConversationFromFirestore(
  uid: string,
  conversationId: string,
): Promise<void> {
  const validUid = assertValidId(uid, 'utilisateur');
  const validConvId = assertValidId(conversationId, 'conversation');
  const convPath = `users/${validUid}/conversations/${validConvId}`;

  try {
    const msgsSnap = await getDocs(
      query(
        collection(db, 'users', validUid, 'conversations', validConvId, 'messages'),
        where('ownerId', '==', validUid),
        limit(100),
      ),
    );
    if (!msgsSnap.empty) {
      const batch = writeBatch(db);
      msgsSnap.docs.forEach((docSnap) => {
        batch.delete(docSnap.ref);
      });
      await batch.commit();
    }
    await deleteDoc(doc(db, 'users', validUid, 'conversations', validConvId));
  } catch (error) {
    handleFirestoreError(error, OperationType.DELETE, convPath);
  }
}
