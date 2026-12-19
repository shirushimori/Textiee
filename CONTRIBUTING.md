# Contributing

Issues and pull requests are welcome.

- Fork the repo, make a branch, and open a PR. Small, focused changes are easier to review.
- Keep it free software. By submitting a PR, you agree your changes are licensed under GPL-3.0-or-later, same as the rest of the repo.
- Do not commit secrets. Publishable Clerk/Supabase keys are fine to ship in the app, but never commit a `service_role` key, signing keystore, `.env.local`, or auth token.
- Do not weaken encryption. If you change `CryptoManager`, `ChatEngine`, `CallManager`, or the Supabase policies, explain what changed and why.
- Test on a device or emulator when you can. There is no automated test suite yet, so mention what you ran in the PR.
- Be decent to other people. Harassment and hate are not welcome here.

Build steps and backend setup are in the [README](README.md) and [supabase/README.md](supabase/README.md).
