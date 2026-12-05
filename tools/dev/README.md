# Optional developer tools (not used by the build)

These Python scripts regenerate checked-in files. The normal build never needs Python.

| Script | Regenerates | Needs |
|---|---|---|
| `generate_icons.py <lucide-static/icons>` | `res/drawable/ic_*.xml`, `ic_launcher_foreground.xml`, `LessonIcons.kt` | Python 3, the `lucide-static` npm package (icons folder) |
| `generate_letter_shapes.py <Lora-Variable.ttf> <Lora-Italic-Variable.ttf>` | `LetterShapes.kt` (day 6 letter styles) | Python 3, `fontTools`, the Lora font files (Google Fonts) |

After regenerating, run `build-release.bat` and check the affected screens.
