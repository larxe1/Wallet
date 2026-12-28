import React, { useId, useState } from 'react';
import { ChevronDown } from 'lucide-react';

const STORAGE_PREFIX = 'money_tracker_dash_section_';

function readStoredOpen(id) {
  try {
    return window.localStorage.getItem(`${STORAGE_PREFIX}${id}`) === '1';
  } catch {
    return false;
  }
}

// Collapsible Dashboard group. Starts closed so the page opens to the essentials;
// the body is not mounted until opened so charts measure correctly.
export default function DashSection({ id, title, summary = '', alert = false, children }) {
  const [open, setOpen] = useState(() => readStoredOpen(id));
  const bodyId = useId();

  const toggle = () => {
    setOpen((prev) => {
      const next = !prev;
      try {
        window.localStorage.setItem(`${STORAGE_PREFIX}${id}`, next ? '1' : '0');
      } catch {
        // Storage unavailable: the section still toggles for this visit.
      }
      return next;
    });
  };

  return (
    <section className={`dash-section ${open ? 'is-open' : ''}`}>
      <button
        type="button"
        className="dash-section-row"
        aria-expanded={open}
        aria-controls={bodyId}
        onClick={toggle}
      >
        <span className="dash-section-title">{title}</span>
        {summary && (
          <span className={`dash-section-summary tabular-nums ${alert ? 'is-alert' : ''}`}>
            {summary}
          </span>
        )}
        <ChevronDown size={18} className="dash-section-chevron" aria-hidden="true" />
      </button>
      {open && (
        <div className="dash-section-body" id={bodyId}>
          {children}
        </div>
      )}
    </section>
  );
}
