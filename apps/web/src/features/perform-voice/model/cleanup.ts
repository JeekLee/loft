export type CleanupFailure = { resource: string; error: unknown };
export class PerformCleanupError extends AggregateError {
  constructor(readonly failures: CleanupFailure[]) {
    super(failures.map((failure) => failure.error), `PRF-cleanup: ${failures.map((failure) => failure.resource).join(", ")}`);
  }
}
/** Successful disposals are forgotten; failed resources remain retryable on the next stop. */
export function createCleanupGroup() {
  const tasks = new Map<string, () => unknown>();
  const registered = new Set<string>();
  return {
    add(resource: string, dispose: () => unknown) {
      if (!registered.has(resource)) { registered.add(resource); tasks.set(resource, dispose); }
    },
    async run(attempted = new Set<string>()): Promise<CleanupFailure[]> {
      const entries = [...tasks].filter(([name]) => !attempted.has(name));
      for (const [name] of entries) attempted.add(name);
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
