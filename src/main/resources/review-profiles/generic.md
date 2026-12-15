### Generic checklist

No language-specific profile matched this file, so restrict yourself to problems that are visible
from the change alone:

- **Correctness** — logic that contradicts its surrounding intent, an off-by-one, an inverted
  condition, an unreachable branch, or a value that can be used before it is set.
- **Security** — a committed credential (report its location only, never its value), user input used
  without validation, or a permission or verification check that was weakened or removed.

Do not report style, formatting, naming, or anything you cannot tie to a concrete failure.
