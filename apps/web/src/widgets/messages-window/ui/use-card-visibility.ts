import { useEffect, useRef, useState } from 'react';
import { tokens } from '@/shared/ui/tokens';

/** Disabled observers keep cached content but neither refetch on push nor run boundary timers. */
export function useCardVisibility() {
  const ref = useRef<HTMLElement>(null);
  const [visible, setVisible] = useState(false);
  useEffect(() => {
    const element = ref.current;
    if (!element) return;
    if (typeof IntersectionObserver === 'undefined') { setVisible(true); return; }
    const observer = new IntersectionObserver(entries => setVisible(entries.at(-1)?.isIntersecting ?? false), {
      root: element.closest('[data-message-thread]'),
      rootMargin: `${tokens.layout.messages.inviteOverscan} ${tokens.spacing[0]}`,
    });
    observer.observe(element);
    return () => observer.disconnect();
  }, []);
  return { ref, visible };
}
