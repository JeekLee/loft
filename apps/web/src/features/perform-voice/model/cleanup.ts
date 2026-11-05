export type CleanupFailure = { resource: string; error: unknown };
export class PerformCleanupError extends AggregateError {
  constructor(readonly failures: CleanupFailure[]) {
    super(failures.map((failure) => failure.error), `PRF-cleanup: ${failures.map((failure) => failure.resource).join(", ")}`);
  }
}
/** Successful disposals are forgotten; failed resources remain retryable on the next stop. */
export function createCleanupGroup() {
  const tasks = new Map<string, () => unknown>();
  return {
    add(resource: string, dispose: () => unknown) { tasks.set(resource, dispose); },
    async run(): Promise<CleanupFailure[]> {
      const entries = [...tasks];
      const results = await Promise.allSettled(entries.map(([, dispose]) => Promise.resolve().then(dispose)));
      const failures: CleanupFailure[] = [];
      results.forEach((result, i) => {
        const [resource, dispose] = entries[i]!;
        if (result.status === "rejected") failures.push({ resource, error: result.reason });
        else if (tasks.get(resource) === dispose) tasks.delete(resource);
      });
      return failures;
    },
  };
}
