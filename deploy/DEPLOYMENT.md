# Website and APK downloads

Live at **authenticator.salidumay.com**: the website in `site/` and the signed release APK,
served by nginx on the VPS at `187.124.138.58` (SSH alias `xponent`, key auth). The same box
runs tracker, bsu-hub and the other salidumay.com subdomains; this site only adds its own
vhost and its own directory and touches nothing else.

## Layout on the server

```
/etc/nginx/sites-available/authenticator   ← deploy/nginx/authenticator.conf (pre-TLS form)
/var/www/authenticator/current             → releases/<stamp>   (the website)
/var/www/authenticator/releases/           one directory per publish, last 3 kept
/var/www/authenticator/downloads/          authenticator-<version>.apk, authenticator-latest.apk → newest
```

| URL | Serves |
|---|---|
| `/` , `/privacy.html` | the website |
| `/downloads/authenticator-1.0.0.apk` | versioned APK, `application/vnd.android.package-archive` |
| `/download` | 302 to `authenticator-latest.apk`, for links shared elsewhere |

APKs sit outside the release directories, so a publish never breaks an older versioned link.

## DNS and TLS (one time)

salidumay.com's DNS is at Hostinger (`aster`/`helios.dns-parking.com`). Add the record in
**hPanel → Domains → salidumay.com → DNS / Nameservers → DNS records**, not through the
hosting panel's "Subdomains" page (that creates records pointing at the shared host instead):

```
Type A    Name authenticator    Points to 187.124.138.58    TTL 300
```

No AAAA record: the VPS vhost listens on IPv4 only, and a stray AAAA would send IPv6 clients
(and certbot's validation) elsewhere. Then:

```bash
getent hosts authenticator.salidumay.com          # on the VPS; expect 187.124.138.58
certbot --nginx -d authenticator.salidumay.com --redirect
```

Certbot edits the installed vhost in place, after which it no longer matches
`deploy/nginx/authenticator.conf`. `publish.sh --provision` refuses to overwrite it. To change
the vhost later, install the file by hand and re-run the certbot command to restore the TLS block.

## Publishing a release

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. `./gradlew testDebugUnitTest lintRelease assembleRelease bundleRelease`
3. In `site/index.html`, update the version, size, APK file name and SHA-256 in the download
   section (`sha256sum app/build/outputs/apk/release/app-release.apk`).
4. `bash deploy/publish.sh` from the project root in Git Bash.

`publish.sh` refuses to publish an APK that is not signed with the release certificate, or a
page whose SHA-256 or file name does not match the APK being uploaded. It switches the
`current` link in one step, updates `authenticator-latest.apk`, prunes old releases and reloads nginx.

## Rollback

```bash
ssh xponent 'cd /var/www/authenticator && ls -1dt releases/*'          # pick the previous stamp
ssh xponent 'cd /var/www/authenticator && ln -sfn releases/<stamp> current.new && mv -T current.new current'
```

To withdraw an APK, point `downloads/authenticator-latest.apk` back at the previous file and
restore the matching page.

## Checks after a publish

```bash
curl -sI https://authenticator.salidumay.com/downloads/authenticator-latest.apk   # 200, APK MIME, Content-Length
curl -s  https://authenticator.salidumay.com/downloads/authenticator-<version>.apk | sha256sum
```
