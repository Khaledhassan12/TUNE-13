# Where TUNE 13 lives

The canonical origin is **https://khaledhassan12.github.io**, his GitHub Pages
site. That is the decision: no bought domain, now or planned.

## What GitHub Pages serves

| Address | What it is | Where it comes from |
| --- | --- | --- |
| `/invite/?c=<CODE>` | the invite page a friend without the app lands on | the `khaledhassan12.github.io` repository |
| `/invite/<CODE>` | the same page for links shared before the query form; the host answers it with its 404 page, which renders the invite | the same repository |
| `/app/` | the web player | the same repository, built from `web/app/` |
| `/.well-known/assetlinks.json` | the App Links association for the phone and TV apps | the same repository |

The app, the extension and the desktop build all point at that origin:
`JamInvite.ORIGIN`, the intent filters in `app/src/main/AndroidManifest.xml` and
`tv/src/main/AndroidManifest.xml`, `web/extension/site.config.ts`,
`web/desktop/package.json`, and the CORS list in
`backend/deploy/tune13-jam.service`.

## What Pages cannot serve, and therefore does not change

A static host cannot run the party server or the presence endpoint. These stay
on the hosts they use today until a server of his own exists:

- the party server default in `app/build.gradle.kts` and `tv/build.gradle.kts`
  (`LISTEN_TOGETHER_SERVER` overrides it for a build),
- the presence endpoint in `shared/src/jvmSharedMain/.../Presence.kt`,
- the deploy and health-check documentation in `backend/`, which describes the
  server that is running now.

`deploy/party-server-cf/` is the prepared replacement for the party server. It is
not deployed. Nothing in the app points at it, and switching to it is a separate
decision with its own go-live page in that directory.

So: the invite page, the player and App Links are on his domain; the party server
and presence are not, because they need a running process. That is a boundary of
the platform, not an unfinished rename.
