# Project status

Status words: Completed, Tested, Partially implemented, Planned, Blocked, Deferred.

## Step 1 — Foundation
| Item | Status |
|---|---|
| Repository, Gradle project, GitHub Actions build | Tested — Actions runs succeed (signed release APK) |
| Day / Night theme with sun/moon toggle (saved) | Completed — waiting for the owner's phone test |
| Language: English / বাংলা / Default bottom sheet | Completed — waiting for the owner's phone test |
| Text size 85–140 % bottom sheet with preview | Completed — waiting for the owner's phone test |
| Home (two studio cards, recent projects) + 4 bottom tabs | Completed — waiting for the owner's phone test |
| Settings (language, text size, theme, about) | Completed — waiting for the owner's phone test |
| Permanent signing key (secrets `VS_KEYSTORE_BASE64` / `VS_KEYSTORE_PASSWORD`) | Completed — used by the Actions build |

## Step 2 — Project Studio (branch `feat/project-studio`)
| Item | Status |
|---|---|
| Room database: projects, characters, scenes, dialogues, dialogue speakers (schema v1 exported) | Completed — build verified only on Actions |
| My Projects: create, edit, duplicate (deep copy), delete with confirmation, search, sort | Completed — not yet tested on a phone |
| Project page: details, status, characters and scenes counts, next-step hint | Completed — not yet tested on a phone |
| Characters: name, gender, age group, role; edit; delete blocked while used in a dialogue | Completed — not yet tested on a phone |
| Scenes: auto-numbered (Scene 01…), optional title, reorder, rename, duplicate, delete | Completed — not yet tested on a phone |
| Dialogues: auto-numbered, Single (one speaker) or Together (2+ speakers), optional script, reorder, edit, delete | Completed — not yet tested on a phone |
| Scene counts: dialogues, speakers, takes to record | Completed — not yet tested on a phone |
| Home: three most recently edited projects | Completed — not yet tested on a phone |
| Domain rules + 27 JVM unit tests (names, numbering, ordering, dialogue speakers, status, search/sort) | Tested — passed locally; Actions runs them on every build |
| Character voice profile, recording, timeline | Planned — steps 3 and 4 |

## Next
Step 3 — Recording. Starts only after the owner's approval.

## Owner actions
1. Install the step 2 APK and try: create a project → add characters → add a scene → add single and "together" dialogues.
2. Report anything that looks wrong or confusing (screenshots help).
