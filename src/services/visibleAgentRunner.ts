import type { AgentStep, JarvisDestination } from '../types/jarvis';

export interface VisibleAgentRect {
  left: number;
  top: number;
  width: number;
  height: number;
}

export interface VisibleAgentStatus {
  isRunning: boolean;
  stepIndex: number;
  totalSteps: number;
  stepLabel: string;
  cursorX: number;
  cursorY: number;
  isTapping: boolean;
  isTyping: boolean;
  targetRect: VisibleAgentRect | null;
}

export const INITIAL_VISIBLE_AGENT_STATUS: VisibleAgentStatus = {
  isRunning: false,
  stepIndex: 0,
  totalSteps: 0,
  stepLabel: '',
  cursorX: 0,
  cursorY: 0,
  isTapping: false,
  isTyping: false,
  targetRect: null,
};

const NAV_TARGET_IDS: Record<JarvisDestination, string> = {
  ASSISTANT: 'nav-assistant',
  NEWS: 'nav-news',
  NOTES: 'nav-notes',
  COORDINATES: 'nav-coordinates',
  REMINDERS: 'nav-reminders',
  SETTINGS: 'nav-settings',
};

function sleep(ms: number, signal: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    if (signal.aborted) {
      reject(new DOMException('Aborted', 'AbortError'));
      return;
    }
    const timer = window.setTimeout(() => {
      signal.removeEventListener('abort', onAbort);
      resolve();
    }, ms);
    const onAbort = () => {
      window.clearTimeout(timer);
      reject(new DOMException('Aborted', 'AbortError'));
    };
    signal.addEventListener('abort', onAbort, { once: true });
  });
}

export function findVisibleTargetElement(targetId: string): HTMLElement | null {
  const escaped =
    typeof CSS !== 'undefined' && typeof CSS.escape === 'function'
      ? CSS.escape(targetId)
      : targetId.replace(/"/g, '\\"');
  const candidates = document.querySelectorAll<HTMLElement>(`[data-jarvis-target="${escaped}"]`);
  for (const el of candidates) {
    const rect = el.getBoundingClientRect();
    const style = window.getComputedStyle(el);
    if (
      rect.width > 0 &&
      rect.height > 0 &&
      style.display !== 'none' &&
      style.visibility !== 'hidden'
    ) {
      return el;
    }
  }
  return null;
}

async function waitForVisibleTargetElement(
  targetId: string,
  signal: AbortSignal,
  timeoutMs = 2400
): Promise<HTMLElement | null> {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    if (signal.aborted) {
      throw new DOMException('Aborted', 'AbortError');
    }
    const found = findVisibleTargetElement(targetId);
    if (found) return found;
    await sleep(60, signal);
  }
  return findVisibleTargetElement(targetId);
}

function setReactInputValue(
  element: HTMLInputElement | HTMLTextAreaElement,
  nextValue: string
): void {
  const proto =
    element instanceof HTMLTextAreaElement
      ? window.HTMLTextAreaElement.prototype
      : window.HTMLInputElement.prototype;
  const nativeSetter = Object.getOwnPropertyDescriptor(proto, 'value')?.set;
  if (nativeSetter) {
    nativeSetter.call(element, nextValue);
  } else {
    element.value = nextValue;
  }
  element.dispatchEvent(new Event('input', { bubbles: true }));
  element.dispatchEvent(new Event('change', { bubbles: true }));
}

function toRect(el: HTMLElement): VisibleAgentRect {
  const r = el.getBoundingClientRect();
  return {
    left: r.left,
    top: r.top,
    width: r.width,
    height: r.height,
  };
}

function normalizeDestination(target: string): JarvisDestination {
  const upper = target.trim().toUpperCase();
  if (
    upper === 'ASSISTANT' ||
    upper === 'NEWS' ||
    upper === 'NOTES' ||
    upper === 'COORDINATES' ||
    upper === 'REMINDERS' ||
    upper === 'SETTINGS'
  ) {
    return upper;
  }
  if (upper.includes('NOTE') || upper.includes('NOT')) return 'NOTES';
  if (upper.includes('SET') || upper.includes('AYAR')) return 'SETTINGS';
  if (upper.includes('NEWS') || upper.includes('HABER') || upper.includes('GUNDEM')) return 'NEWS';
  if (upper.includes('REMIND') || upper.includes('ALARM') || upper.includes('HATIRLAT')) return 'REMINDERS';
  if (upper.includes('COORD') || upper.includes('NOKTA')) return 'COORDINATES';
  return 'ASSISTANT';
}

export async function runVisibleUiWorkflow(params: {
  steps: AgentStep[];
  signal: AbortSignal;
  onStatusChange: (status: VisibleAgentStatus) => void;
  onNavigateFallback: (dest: JarvisDestination) => void;
  onOpenExternal: (url: string) => void;
}): Promise<{ completedSteps: number; failedStepLabel?: string }> {
  const { steps, signal, onStatusChange, onNavigateFallback, onOpenExternal } = params;
  const startX = typeof window !== 'undefined' ? window.innerWidth * 0.5 : 300;
  const startY = typeof window !== 'undefined' ? Math.max(120, window.innerHeight - 96) : 500;

  let cursorX = startX;
  let cursorY = startY;
  let completedSteps = 0;

  const emit = (patch: Partial<VisibleAgentStatus>) => {
    onStatusChange({
      isRunning: true,
      stepIndex: completedSteps,
      totalSteps: steps.length,
      stepLabel: '',
      cursorX,
      cursorY,
      isTapping: false,
      isTyping: false,
      targetRect: null,
      ...patch,
    });
  };

  const moveAndTapElement = async (
    el: HTMLElement,
    stepIdx: number,
    stepLabel: string
  ) => {
    el.scrollIntoView({ behavior: 'smooth', block: 'center' });
    await sleep(240, signal);

    const rect = toRect(el);
    cursorX = rect.left + rect.width / 2;
    cursorY = rect.top + rect.height / 2;

    emit({
      stepIndex: stepIdx,
      stepLabel,
      cursorX,
      cursorY,
      targetRect: rect,
      isTapping: false,
      isTyping: false,
    });

    await sleep(420, signal);

    emit({
      stepIndex: stepIdx,
      stepLabel,
      cursorX,
      cursorY,
      targetRect: rect,
      isTapping: true,
    });

    await sleep(170, signal);
    el.click();

    emit({
      stepIndex: stepIdx,
      stepLabel,
      cursorX,
      cursorY,
      targetRect: rect,
      isTapping: false,
    });

    await sleep(240, signal);
  };

  try {
    emit({
      stepIndex: 0,
      stepLabel: steps[0]?.label || 'Ekran kontrolü başlatılıyor…',
    });
    await sleep(140, signal);

    for (let i = 0; i < steps.length; i++) {
      const step = steps[i];
      const label = step.label || `Adım ${i + 1}`;

      if (step.type === 'navigate') {
        const dest = normalizeDestination(step.target);
        const navTargetId = NAV_TARGET_IDS[dest];
        const navEl = await waitForVisibleTargetElement(navTargetId, signal, 900);
        if (navEl) {
          await moveAndTapElement(navEl, i, label);
        } else {
          emit({ stepIndex: i, stepLabel: label });
          onNavigateFallback(dest);
          await sleep(260, signal);
        }
        completedSteps += 1;
        continue;
      }

      if (step.type === 'click_target') {
        const el = await waitForVisibleTargetElement(step.target, signal, 2400);
        if (!el) {
          return { completedSteps, failedStepLabel: `${label} (hedef bulunamadı)` };
        }
        await moveAndTapElement(el, i, label);
        completedSteps += 1;
        continue;
      }

      if (step.type === 'type_text') {
        const el = await waitForVisibleTargetElement(step.target, signal, 2400);
        if (
          !el ||
          (!(el instanceof HTMLInputElement) && !(el instanceof HTMLTextAreaElement))
        ) {
          return { completedSteps, failedStepLabel: `${label} (metin alanı bulunamadı)` };
        }

        el.scrollIntoView({ behavior: 'smooth', block: 'center' });
        await sleep(220, signal);

        const rect = toRect(el);
        cursorX = rect.left + Math.min(rect.width * 0.45, 140);
        cursorY = rect.top + rect.height / 2;

        emit({
          stepIndex: i,
          stepLabel: label,
          cursorX,
          cursorY,
          targetRect: rect,
        });
        await sleep(380, signal);

        emit({
          stepIndex: i,
          stepLabel: label,
          cursorX,
          cursorY,
          targetRect: rect,
          isTapping: true,
        });
        await sleep(140, signal);
        el.focus();

        const fullText = step.value ?? '';
        setReactInputValue(el, '');
        const chunkSize = fullText.length > 90 ? 3 : fullText.length > 40 ? 2 : 1;
        const charDelay = fullText.length > 90 ? 28 : fullText.length > 40 ? 38 : 55;

        for (let pos = chunkSize; pos <= fullText.length + chunkSize - 1; pos += chunkSize) {
          const partial = fullText.slice(0, Math.min(fullText.length, pos));
          setReactInputValue(el, partial);
          emit({
            stepIndex: i,
            stepLabel: label,
            cursorX,
            cursorY,
            targetRect: rect,
            isTapping: false,
            isTyping: true,
          });
          if (partial.length >= fullText.length) break;
          await sleep(charDelay, signal);
        }

        emit({
          stepIndex: i,
          stepLabel: label,
          cursorX,
          cursorY,
          targetRect: rect,
          isTyping: false,
        });
        await sleep(260, signal);
        completedSteps += 1;
        continue;
      }

      if (step.type === 'open_external') {
        emit({ stepIndex: i, stepLabel: label });
        onOpenExternal(step.target);
        await sleep(300, signal);
        completedSteps += 1;
        continue;
      }

      if (step.type === 'wait') {
        emit({ stepIndex: i, stepLabel: label });
        await sleep(step.delayMs ?? 500, signal);
        completedSteps += 1;
      }
    }

    emit({
      stepIndex: steps.length,
      stepLabel: 'İşlem ekranda tamamlandı',
      targetRect: null,
      isTapping: false,
      isTyping: false,
    });
    await sleep(450, signal);
    return { completedSteps };
  } finally {
    onStatusChange(INITIAL_VISIBLE_AGENT_STATUS);
  }
}
