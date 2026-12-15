### YAML / config checklist

- **Committed secrets** — a password, API key, token, connection string with credentials, private
  key, or certificate key material written as a literal value. Report the LOCATION only; never
  reproduce the value.
- **Wrong environment values** — a production file pointing at a staging or localhost host, a debug
  or verbose flag enabled, TLS verification disabled, or a permissive CORS origin (`*`) in a
  non-development file.
- **Broken pipeline syntax** — a step or job referencing an undefined variable, anchor, or needs
  target; indentation that changes the nesting from what the surrounding file implies; a duplicate
  key (the last one silently wins).
- **Resource and reliability settings** — a missing or implausible timeout, a retry count with no
  backoff, a replica or memory limit that contradicts the rest of the file.
- **Dangerous defaults** — a public bind address, an open security group, or an authentication
  requirement turned off.
