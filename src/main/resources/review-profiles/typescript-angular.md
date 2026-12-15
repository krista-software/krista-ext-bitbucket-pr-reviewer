### TypeScript / Angular checklist

- **RxJS subscription leaks** — a `.subscribe()` in a component with no matching teardown: no
  `takeUntil(destroy$)`, no `takeUntilDestroyed()`, no stored `Subscription` unsubscribed in
  `ngOnDestroy`, and not replaced by the `async` pipe in the template.
- **Missing `async` pipe** — manual subscribe-and-assign where the template could bind the observable
  directly, especially when it also skips change detection.
- **Change detection pitfalls** — mutating an object or array in place while the component is
  `OnPush` (the view will not update); a function call or a new object literal in a template binding,
  re-evaluated on every cycle; `markForCheck`/`detectChanges` called after the component is destroyed.
- **`any` leaking into a public API** — an exported function, `@Input`, `@Output`, or service method
  typed `any` or `object`, or an unchecked `as` cast that defeats the type system at a boundary.
- **Unsafe HTML / XSS** — `innerHTML` bound to a value derived from user input, `bypassSecurityTrust*`
  on anything not provably constant, or `document.write`/`eval` on dynamic content.
- **Unhandled promise rejections** — an `async` call with no `await`, no `.catch()`, and no surrounding
  try/catch; a floating promise in a lifecycle hook.
- **Wrong lifecycle hook** — DOM or `@ViewChild` access in `ngOnInit` rather than `ngAfterViewInit`;
  work in `ngOnChanges` that should run once in `ngOnInit`; subscriptions created in a hook that fires
  repeatedly.
