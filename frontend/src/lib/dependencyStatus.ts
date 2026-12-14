export interface DependencyFailure {
  retry?: () => Promise<unknown>;
  correlationId?: string;
}

export interface DependencyState {
  visible: boolean;
  retrying: boolean;
  correlationId?: string;
}

type Listener = (state: DependencyState) => void;

let failure: DependencyFailure = {};
let state: DependencyState = { visible: false, retrying: false };
const listeners = new Set<Listener>();

function emit(next: DependencyState): void {
  state = next;
  listeners.forEach((listener) => listener(state));
}

export function reportDependencyFailure(
  retry?: () => Promise<unknown>,
  correlationId?: string,
): void {
  failure = { retry, correlationId };
  emit({ visible: true, retrying: false, correlationId });
}

export function clearDependencyFailure(): void {
  failure = {};
  emit({ visible: false, retrying: false });
}

export function getDependencyState(): DependencyState {
  return state;
}

export function subscribeDependency(listener: Listener): () => void {
  listeners.add(listener);
  listener(state);
  return () => listeners.delete(listener);
}

export async function retryDependency(): Promise<void> {
  if (!failure.retry) {
    clearDependencyFailure();
    return;
  }
  emit({ visible: true, retrying: true, correlationId: failure.correlationId });
  try {
    await failure.retry();
    clearDependencyFailure();
  } catch {
    emit({ visible: true, retrying: false, correlationId: failure.correlationId });
  }
}
