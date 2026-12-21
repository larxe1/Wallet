import React, { createContext, useCallback, useContext, useEffect, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import { AlertCircle, AlertTriangle, CheckCircle2, Info, X } from 'lucide-react';
import '../components/Feedback.css';

const FeedbackContext = createContext({
  showToast: () => {},
  confirm: async () => false,
});

const TOAST_ICONS = {
  success: CheckCircle2,
  error: AlertCircle,
  warning: AlertTriangle,
  info: Info,
};

export const FeedbackProvider = ({ children }) => {
  const [toasts, setToasts] = useState([]);
  const [confirmState, setConfirmState] = useState(null);
  const dialogRef = useRef(null);
  const resolverRef = useRef(null);
  const timersRef = useRef(new Map());

  const dismissToast = useCallback((id) => {
    const entry = timersRef.current.get(id);
    if (entry?.timerId) {
      clearTimeout(entry.timerId);
    }
    timersRef.current.delete(id);
    setToasts((prev) => prev.filter((item) => item.id !== id));
  }, []);

  const scheduleToastDismiss = useCallback(
    (id, delayMs) => {
      const existing = timersRef.current.get(id);
      if (existing?.timerId) {
        clearTimeout(existing.timerId);
      }
      const safeDelay = Math.max(0, Number(delayMs) || 0);
      const timerId = setTimeout(() => {
        dismissToast(id);
      }, safeDelay);
      timersRef.current.set(id, {
        timerId,
        remaining: safeDelay,
        startedAt: Date.now(),
        paused: false,
      });
    },
    [dismissToast]
  );

  const pauseToast = useCallback((id) => {
    const entry = timersRef.current.get(id);
    if (!entry || entry.paused) return;
    if (entry.timerId) {
      clearTimeout(entry.timerId);
    }
    const elapsed = Math.max(0, Date.now() - entry.startedAt);
    timersRef.current.set(id, {
      timerId: null,
      remaining: Math.max(0, entry.remaining - elapsed),
      startedAt: 0,
      paused: true,
    });
  }, []);

  const resumeToast = useCallback(
    (id) => {
      const entry = timersRef.current.get(id);
      if (!entry || !entry.paused) return;
      scheduleToastDismiss(id, entry.remaining);
    },
    [scheduleToastDismiss]
  );

  const showToast = useCallback(
    (message, type = 'info', options = {}) => {
      const opts = options && typeof options === 'object' ? options : {};
      const actionLabel = opts.actionLabel ? String(opts.actionLabel) : null;
      const onAction = typeof opts.onAction === 'function' ? opts.onAction : null;
      const rawDuration = Number(opts.duration);
      const defaultDuration = actionLabel ? 6000 : 3800;
      const duration =
        Number.isFinite(rawDuration) && rawDuration > 0 ? rawDuration : defaultDuration;

      const id = `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
      const normalizedType = TOAST_ICONS[type] ? type : 'info';

      setToasts((prev) => {
        const dropped = prev.slice(0, Math.max(0, prev.length - 3));
        for (const item of dropped) {
          const entry = timersRef.current.get(item.id);
          if (entry?.timerId) clearTimeout(entry.timerId);
          timersRef.current.delete(item.id);
        }
        return [
          ...prev.slice(-3),
          {
            id,
            message: String(message),
            type: normalizedType,
            actionLabel,
            onAction,
          },
        ];
      });

      scheduleToastDismiss(id, duration);
    },
    [scheduleToastDismiss]
  );

  const handleToastAction = useCallback(
    (toast) => {
      dismissToast(toast.id);
      if (typeof toast.onAction === 'function') {
        toast.onAction();
      }
    },
    [dismissToast]
  );

  useEffect(() => {
    const timers = timersRef.current;
    return () => {
      timers.forEach((entry) => {
        if (entry?.timerId) clearTimeout(entry.timerId);
      });
      timers.clear();
      if (resolverRef.current) {
        resolverRef.current(false);
        resolverRef.current = null;
      }
    };
  }, []);

  const resolveConfirm = useCallback((result) => {
    const dialog = dialogRef.current;
    if (dialog?.open) {
      dialog.close();
    }
    const resolve = resolverRef.current;
    resolverRef.current = null;
    setConfirmState(null);
    if (resolve) {
      resolve(Boolean(result));
    }
  }, []);

  const confirm = useCallback(
    ({
      title = 'Confirm action',
      message = 'Are you sure you want to continue?',
      confirmText = 'Confirm',
      cancelText = 'Cancel',
      variant = 'danger',
    } = {}) => {
      if (resolverRef.current) {
        resolverRef.current(false);
        resolverRef.current = null;
      }

      return new Promise((resolve) => {
        resolverRef.current = resolve;
        setConfirmState({ title, message, confirmText, cancelText, variant });
      });
    },
    []
  );

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;

    if (confirmState) {
      if (!dialog.open) {
        dialog.showModal();
      }
    } else if (dialog.open) {
      dialog.close();
    }
  }, [confirmState]);

  const handleBackdropClick = (e) => {
    if (e.target === dialogRef.current) {
      resolveConfirm(false);
    }
  };

  const handleDialogCancel = (e) => {
    e.preventDefault();
    resolveConfirm(false);
  };

  const isDanger = confirmState?.variant === 'danger';
  const isWarning = confirmState?.variant === 'warning';

  return (
    <FeedbackContext.Provider value={{ showToast, confirm }}>
      {children}

      {/* Top-right Toast Stack */}
      <div className="feedback-toast-region" aria-live="polite" aria-atomic="false">
        <AnimatePresence initial={false}>
          {toasts.map((toast) => {
            const Icon = TOAST_ICONS[toast.type] || Info;
            return (
              <motion.div
                key={toast.id}
                layout
                initial={{ opacity: 0, x: 24, scale: 0.96 }}
                animate={{ opacity: 1, x: 0, scale: 1 }}
                exit={{ opacity: 0, x: 20, scale: 0.96 }}
                transition={{ duration: 0.22, ease: [0.16, 1, 0.3, 1] }}
                className={`feedback-toast feedback-toast--${toast.type}`}
                role={toast.type === 'error' ? 'alert' : 'status'}
                onMouseEnter={() => pauseToast(toast.id)}
                onMouseLeave={() => resumeToast(toast.id)}
              >
                <span className={`feedback-toast-icon feedback-toast-icon--${toast.type}`} aria-hidden="true">
                  <Icon size={17} strokeWidth={2.1} />
                </span>
                <p className="feedback-toast-message">{toast.message}</p>
                {toast.actionLabel && toast.onAction && (
                  <button
                    type="button"
                    className="feedback-toast-action"
                    onClick={() => handleToastAction(toast)}
                  >
                    {toast.actionLabel}
                  </button>
                )}
                <button
                  type="button"
                  className="feedback-toast-close"
                  onClick={() => dismissToast(toast.id)}
                  aria-label="Dismiss notification"
                >
                  <X size={15} />
                </button>
              </motion.div>
            );
          })}
        </AnimatePresence>
      </div>

      {/* Native Accessible Confirm Dialog */}
      <dialog
        ref={dialogRef}
        className="feedback-confirm-dialog"
        aria-labelledby="feedback-confirm-title"
        aria-describedby="feedback-confirm-message"
        onCancel={handleDialogCancel}
        onClick={handleBackdropClick}
      >
        {confirmState && (
          <div className="feedback-confirm-card">
            <div className="feedback-confirm-header">
              <div
                className={`feedback-confirm-badge ${
                  isDanger ? 'is-danger' : isWarning ? 'is-warning' : 'is-info'
                }`}
                aria-hidden="true"
              >
                {isDanger || isWarning ? <AlertTriangle size={20} /> : <Info size={20} />}
              </div>
              <div className="feedback-confirm-copy">
                <h2 id="feedback-confirm-title">{confirmState.title}</h2>
                <p id="feedback-confirm-message">{confirmState.message}</p>
              </div>
            </div>

            <div className="feedback-confirm-actions">
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => resolveConfirm(false)}
                autoFocus={isDanger}
              >
                {confirmState.cancelText}
              </button>
              <button
                type="button"
                className={`btn ${isDanger ? 'btn-danger' : 'btn-primary'}`}
                onClick={() => resolveConfirm(true)}
                autoFocus={!isDanger}
              >
                {confirmState.confirmText}
              </button>
            </div>
          </div>
        )}
      </dialog>
    </FeedbackContext.Provider>
  );
};

export const useFeedback = () => useContext(FeedbackContext);
