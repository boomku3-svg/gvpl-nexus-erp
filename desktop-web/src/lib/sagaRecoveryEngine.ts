import { scrubSensitiveSecrets } from './enterpriseSecurityGuards.ts';

export type SagaType =
  | 'GRN_STOCK_PO'
  | 'PRODUCTION_STAGE_TRANSITION'
  | 'DISPATCH_STOCK_SERIAL_GST'
  | 'CLOUD_STORAGE_MIGRATION';

export type SagaStatus =
  | 'COMPLETED'
  | 'COMPENSATED_PARKED'
  | 'NEEDS_MANUAL_COMPENSATION'
  | 'RESOLVED';

export interface SagaStep {
  id: string;
  label: string;
  maxRetries?: number;
  execute: () => Promise<void> | void;
  compensate: () => Promise<void> | void;
}

export interface SagaExecutionRecord {
  sagaId: string;
  type: SagaType;
  referenceId: string;
  status: SagaStatus;
  completedSteps: string[];
  compensatedSteps: string[];
  failedStepId?: string;
  errorSummary: string;
  attempts: number;
  updatedAtMs: number;
}

export interface RecoveryQueueSummary {
  totalParked: number;
  needsManualCompensation: number;
  compensatedCount: number;
  resolvedCount: number;
}

export const SAGA_TYPE_LABELS: Record<SagaType, string> = {
  GRN_STOCK_PO: 'GRN -> Stock -> PO',
  PRODUCTION_STAGE_TRANSITION: 'Production Stage Transition',
  DISPATCH_STOCK_SERIAL_GST: 'Dispatch -> Stock -> Serial -> GST',
  CLOUD_STORAGE_MIGRATION: 'Cloud Storage Migration',
};

function sleepMs(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

/**
 * Multi-step ERP Saga orchestrator with bounded retries, reverse-order compensation
 * on terminal mid-flight failure, and an Admin Recovery Queue.
 */
export class SagaRecoveryEngine {
  private readonly recoveryQueue = new Map<string, SagaExecutionRecord>();
  private readonly maxParkedRecords: number;

  constructor(maxParkedRecords = 100) {
    this.maxParkedRecords = Math.max(10, maxParkedRecords);
  }

  async executeSaga(params: {
    sagaId: string;
    type: SagaType;
    referenceId: string;
    steps: SagaStep[];
    retryDelayMs?: number;
  }): Promise<SagaExecutionRecord> {
    const { sagaId, type, referenceId, steps, retryDelayMs = 0 } = params;
    const completed: SagaStep[] = [];
    let attemptsUsed = 0;
    let failedStep: SagaStep | undefined;
    let failureMessage = '';

    for (const step of steps) {
      const allowedAttempts = Math.max(0, step.maxRetries ?? 1) + 1;
      let succeeded = false;
      let lastError: unknown;

      for (let attempt = 1; attempt <= allowedAttempts; attempt += 1) {
        attemptsUsed += 1;
        try {
          await step.execute();
          succeeded = true;
          break;
        } catch (err) {
          lastError = err;
          if (attempt < allowedAttempts && retryDelayMs > 0) {
            await sleepMs(retryDelayMs * attempt);
          }
        }
      }

      if (succeeded) {
        completed.push(step);
      } else {
        failedStep = step;
        const msg = lastError instanceof Error ? lastError.message : String(lastError ?? `Step ${step.id} failed`);
        failureMessage = scrubSensitiveSecrets(msg).slice(0, 240);
        break;
      }
    }

    if (!failedStep) {
      const record: SagaExecutionRecord = {
        sagaId,
        type,
        referenceId,
        status: 'COMPLETED',
        completedSteps: completed.map((s) => s.id),
        compensatedSteps: [],
        errorSummary: '',
        attempts: Math.max(1, attemptsUsed),
        updatedAtMs: Date.now(),
      };
      this.recoveryQueue.delete(sagaId);
      return record;
    }

    // Compensate prior completed steps in strict reverse order
    const compensatedIds: string[] = [];
    let compensationFailed = false;
    const compErrors: string[] = [];

    for (let i = completed.length - 1; i >= 0; i -= 1) {
      const prior = completed[i];
      try {
        await prior.compensate();
        compensatedIds.push(prior.id);
      } catch (err) {
        compensationFailed = true;
        const msg = err instanceof Error ? err.message : String(err ?? 'compensation error');
        compErrors.push(`${prior.id}: ${scrubSensitiveSecrets(msg).slice(0, 100)}`);
      }
    }

    const combinedError = (
      compErrors.length === 0
        ? failureMessage
        : `${failureMessage} | Compensation errors: ${compErrors.join('; ')}`
    ).slice(0, 420);

    const parked: SagaExecutionRecord = {
      sagaId,
      type,
      referenceId,
      status: compensationFailed ? 'NEEDS_MANUAL_COMPENSATION' : 'COMPENSATED_PARKED',
      completedSteps: completed.map((s) => s.id),
      compensatedSteps: compensatedIds,
      failedStepId: failedStep.id,
      errorSummary: combinedError,
      attempts: Math.max(1, attemptsUsed),
      updatedAtMs: Date.now(),
    };

    this.recoveryQueue.set(sagaId, parked);
    while (this.recoveryQueue.size > this.maxParkedRecords) {
      const oldestKey = this.recoveryQueue.keys().next().value;
      if (!oldestKey) break;
      this.recoveryQueue.delete(oldestKey);
    }
    return parked;
  }

  listParkedSagas(includeResolved = false): SagaExecutionRecord[] {
    return Array.from(this.recoveryQueue.values())
      .filter((r) => includeResolved || r.status !== 'RESOLVED')
      .sort((a, b) => b.updatedAtMs - a.updatedAtMs);
  }

  markResolved(sagaId: string): boolean {
    const existing = this.recoveryQueue.get(sagaId);
    if (!existing) return false;
    this.recoveryQueue.set(sagaId, {
      ...existing,
      status: 'RESOLVED',
      updatedAtMs: Date.now(),
    });
    return true;
  }

  removeFromQueue(sagaId: string): boolean {
    return this.recoveryQueue.delete(sagaId);
  }

  summary(): RecoveryQueueSummary {
    let needsManualCompensation = 0;
    let compensatedCount = 0;
    let resolvedCount = 0;
    for (const r of this.recoveryQueue.values()) {
      if (r.status === 'NEEDS_MANUAL_COMPENSATION') needsManualCompensation += 1;
      else if (r.status === 'COMPENSATED_PARKED') compensatedCount += 1;
      else if (r.status === 'RESOLVED') resolvedCount += 1;
    }
    return {
      totalParked: needsManualCompensation + compensatedCount,
      needsManualCompensation,
      compensatedCount,
      resolvedCount,
    };
  }

  clearAll(): void {
    this.recoveryQueue.clear();
  }
}

export const sharedSagaRecovery = new SagaRecoveryEngine();
