/**
 * Synchronous in-flight guard that prevents duplicate rapid-tap submissions
 * across async operations. Releases automatically in `finally` on both
 * success and failure so the caller can never get stuck locked.
 */
export function createSubmitGuard() {
  let inFlight = false;

  return {
    get isInFlight() {
      return inFlight;
    },
    tryAcquire() {
      if (inFlight) return false;
      inFlight = true;
      return true;
    },
    release() {
      inFlight = false;
    },
    async run(task) {
      if (inFlight) {
        return { skipped: true, value: undefined };
      }
      inFlight = true;
      try {
        const value = await task();
        return { skipped: false, value };
      } finally {
        inFlight = false;
      }
    },
  };
}
