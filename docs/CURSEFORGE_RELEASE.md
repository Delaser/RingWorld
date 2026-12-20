# CurseForge release workflow

RingWorld's official project is [1645598](https://www.curseforge.com/minecraft/mc-mods/ringworld).
Use the [current JAR export runbook](JAR_EXPORT.md) for qualification, staging
and the supported version and loader files. The 1.0 staging command is historical.

## Submission and verification

Use the API only. Until the owner authorizes public release, keep the qualified
JARs local. CurseForge accepts `isMarkedForManualRelease` on `upload-file` only.
Its documented `update-file` fields cannot release an existing hold.

Dry-run `scripts/publish_qualified_release.py` with `--host curseforge`,
`--release-after-approval`, the qualified stage and the loader. Verify the
checksum, metadata and `isMarkedForManualRelease: false`. Use the same arguments
with `--execute`, `CURSEFORGE_API_TOKEN` (or `CURSEFORGE`) and an authorization file with action
`publish-curseforge-after-approval` bound to this exact JAR and source.
Submit serially in the agreed order. For 1.6, finish with 26.4 Fabric followed
by 26.4 NeoForge. Moderation timing is independent of submission order.

Upload only one standalone runtime JAR per file. Select the correct game group,
loader, Client and Server, and release channel. Require Fabric API project
306612 only on Fabric; NeoForge has no external dependency. Changelogs describe
changes and fixes, with the generated immutable corresponding-source link.
Do not paste installation instructions, project descriptions or test reports.

Record the returned ID and moderation state, verify the public listing, and
independently download/hash each hosted JAR before claiming publication. After
an uncertain failure, inspect the listing before retrying to avoid duplicates.
Keep diagnostic screenshots out of the public showcase gallery.

## Author API contract

The repository publisher uses the author upload endpoint
`https://minecraft.curseforge.com/api/projects/1645598/upload-file`, with
`X-Api-Token`, multipart JSON `metadata` and the runtime `file`. Credentials must
remain outside source, stages and logs. The retained live schema findings require
integer relation `projectID`, a dependency `slug`, and omission of `relations`
when there are no dependencies. The current publisher enforces the reviewed
Fabric API relation and validates metadata before a request.

[Official API reference](https://support.curseforge.com/support/solutions/articles/9000197321-curseforge-upload-api).
This audit performs no live submission and does not newly qualify the API end
to end. Earlier API failures and UI fallbacks remain in publication records.

## Historical releases

- [1.3 publication](RELEASE_1_3_PUBLICATION_2026-09-30.md): six files, source,
  submitted states and independently matched CDN hashes.
- [1.2 publication](RELEASE_1_2_PUBLICATION_2026-09-20.md).
- [1.1 publication](RELEASE_1_1_PUBLICATION_2026-08-27.md).
- [1.0 owner sign-off and publication context](OWNER_RELEASE_SIGNOFF_2026-08-09.md).

Historical release inputs and approvals do not authorize a new upload.
