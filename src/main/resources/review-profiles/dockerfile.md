### Dockerfile checklist

- **Base image pinning** — `FROM image:latest`, a bare `FROM image`, or a floating major tag. Pin a
  specific version, ideally by digest.
- **Running as root** — no `USER` instruction, or a `USER root` left in place at the end of the file.
- **Secrets in layers** — an `ARG`/`ENV` holding a token or password, a credential file `COPY`ed in
  and deleted in a later layer (it stays in the earlier layer), or a `RUN` that curls an authenticated
  URL with an inline token.
- **Cache-busting order** — `COPY . .` before the dependency-install step, which invalidates the
  dependency layer on every source change. Copy the manifest, install, then copy the source.
- **Unbounded or unverified downloads** — `curl | sh`, or a fetched artifact with no checksum check.
- **Missing cleanup** — a package-manager cache left in the image in the same `RUN` layer that
  created it.
