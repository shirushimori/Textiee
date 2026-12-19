# contributing

yo. issues and PRs are welcome. english or japanese is fine (my japanese is around N5, so simple japanese helps lol).

a few things:

- fork it, make a branch, open a PR. small focused changes are easier to review than a 40-file rewrite.
- keep it free software. by sending a PR you agree your changes are licensed under GPL-3.0-or-later, same as the rest of the repo.
- don't commit secrets. publishable Clerk/Supabase keys are whatever, but never commit a `service_role` key, signing keystore, `.env.local`, or a token.
- don't break encryption on purpose. if you touch `CryptoManager`, `ChatEngine`, `CallManager`, or the SQL policies, explain what changed and why in the PR.
- test on an actual device/emulator if you can. there's no test suite yet, so say what you ran.
- be normal. no identity-based slurs, harassment, etc. the rude japanese in the README is a language note, not a license to be weird to people here.

build/run steps and the backend setup are in the [README](README.md) and [supabase/README.md](supabase/README.md).

thanks for looking. ありがとうございます。
