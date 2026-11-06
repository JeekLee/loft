import { vi } from "vitest";

type Job = { id: number; due: number; interval: number | null; run: () => void };
/** Test-only browser clock: hidden delivery at global 1 s boundaries, no interval catch-up storm.
 * freeze() moves wall/performance/injected clocks without delivering work, as a suspended page does.
 * Visible delivery retains exact deadlines; microtasks run at each callback's observed delivery instant.
 */
export function createThrottledClock(start: number) {
  vi.useFakeTimers(); vi.setSystemTime(start);
  let now = start, hidden = false, serial = 0;
  const jobs = new Map<number, Job>();
  const observed = vi.spyOn(Date, "now").mockImplementation(() => now);
  const monotonic = vi.spyOn(performance, "now").mockImplementation(() => now - start);
  const add = (run: () => void, delay = 0, interval: number | null = null) => {
    const id = ++serial; jobs.set(id, { id, due: now + Math.max(0, delay), interval, run }); return id;
  };
  const timeout = vi.spyOn(globalThis, "setTimeout").mockImplementation(((run: () => void, ms = 0) => add(run, ms)) as typeof setTimeout);
  const interval = vi.spyOn(globalThis, "setInterval").mockImplementation(((run: () => void, ms = 0) => add(run, ms, Math.max(1, ms))) as typeof setInterval);
  const clearTimeoutSpy = vi.spyOn(globalThis, "clearTimeout").mockImplementation(id => { jobs.delete(Number(id)); });
  const clearIntervalSpy = vi.spyOn(globalThis, "clearInterval").mockImplementation(id => { jobs.delete(Number(id)); });
  const descriptor = Object.getOwnPropertyDescriptor(document, "visibilityState");
  const setNow = (value: number) => { now = value; vi.setSystemTime(value); };
  const flush = () => vi.advanceTimersByTimeAsync(0);
  return {
    now: () => now,
    hidden(value: boolean) {
      hidden = value;
      Object.defineProperty(document, "visibilityState", { configurable: true, value: value ? "hidden" : "visible" });
      document.dispatchEvent(new Event("visibilitychange"));
    },
    freeze(ms: number) { setNow(now + ms); },
    async advance(ms: number) {
      const target = now + ms;
      await flush();
      for (;;) {
        const delivery = (job: Job) => hidden
          ? Math.max((Math.floor(now / 1000) + 1) * 1000, Math.ceil(job.due / 1000) * 1000)
          : Math.max(now, job.due);
        const next = [...jobs.values()].map(job => ({ job, at: delivery(job) }))
          .filter(next => next.at <= target).sort((a, b) => a.at - b.at || a.job.id - b.job.id)[0];
        if (!next) break;
        setNow(next.at);
        // All jobs eligible for this hidden tick share one delivery instant. Timers recursively
        // scheduled by them wait for the next tick; overdue intervals each fire only once.
        const batch = [...jobs.values()].filter(job => job.due <= now).sort((a, b) => a.id - b.id);
        for (const job of batch) {
          if (!jobs.has(job.id)) continue;
          if (job.interval === null) jobs.delete(job.id); else job.due = now + job.interval;
          job.run(); await flush();
        }
      }
      setNow(target); await flush();
    },
    dispose() {
      jobs.clear(); timeout.mockRestore(); interval.mockRestore(); clearTimeoutSpy.mockRestore(); clearIntervalSpy.mockRestore();
      observed.mockRestore(); monotonic.mockRestore();
      if (descriptor) Object.defineProperty(document, "visibilityState", descriptor); else Reflect.deleteProperty(document, "visibilityState");
    },
  };
}
