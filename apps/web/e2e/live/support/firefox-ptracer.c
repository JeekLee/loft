/*
 * LD_PRELOAD shim for live e2e stall diagnostics (KI-066, README "Native stacks of a frozen Firefox").
 * Yama ptrace_scope=1 lets a process be traced only by its ancestors; gdb started by the test runner is not one of
 * Firefox's. Each Firefox process (and every forkserver child, via pthread_atfork) declares any tracer allowed.
 * Test hosts only: never preload this into a browser you use.
 *
 *   cc -shared -fPIC -O2 -o /tmp/libptracer.so apps/web/e2e/live/support/firefox-ptracer.c
 *   LOFT_E2E_FIREFOX_PTRACER=/tmp/libptracer.so corepack pnpm e2e:live perform.spec.ts
 */
#include <pthread.h>
#include <sys/prctl.h>
#ifndef PR_SET_PTRACER
#define PR_SET_PTRACER 0x59616d61
#endif
static void allow(void) { prctl(PR_SET_PTRACER, (unsigned long)-1, 0, 0, 0); }
__attribute__((constructor)) static void init(void) { allow(); pthread_atfork(0, 0, allow); }
