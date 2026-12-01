# Calendars launcher icon: month scene + today's date

The final icon set from the round 5 month landscapes (`../icon-exploration/round-5`). Every icon is two layers, so the date is never baked into a picture:

- **Background:** one scene per month, 12 in total, with no date.
- **Foreground:** today's date, 31 in total: white Fredoka with a flat shadow, identical in every month.

On Android these are exactly the adaptive icon's `background` and `foreground` layers. A monochrome date layer (31) is included for Android 13+ themed icons.

![Year](preview/year.png)
![Layers](preview/layers.png)
![All dates](preview/dates.png)

## Picks

| Month | Scene | From round 5 |
|---|---|---|
| Jan | Red sled and its tracks in the snow | B |
| Feb | Snowman at a lilac dusk | A |
| Mar | Snowdrops and the last snow | A |
| Apr | Branch with new leaf buds | A |
| May | Daisies and a butterfly | A |
| Jun | Midsummer sun and a cloud | A |
| Jul | The sea and a sailboat | A |
| Aug | Sunflowers under a hot summer sky | A |
| Sep | Birds heading south over the first yellow trees | B |
| Oct | **Reworked from B:** a dark autumn night, not orange. Deep plum sky, dark hills, a crescent moon, a few muted falling leaves; the carved jack-o'-lantern is the only warm light, with a soft glow around it | B, reworked |
| Nov | **Reworked from B:** heavier rain over the whole scene; the red umbrella is 40 % larger and lower, its handle running off the bottom; no puddle | B, reworked |
| Dec | Winter night, snowfall, a fir with lights | B |

## Files

| Path | What |
|---|---|
| `android/res/drawable/ic_cal_bg_MM.xml` | 12 backgrounds as VectorDrawables (108dp, viewport 768, filling the whole canvas edge to edge) |
| `android/res/drawable/ic_cal_date_DD.xml` | 31 date layers (transparent, number + shadow) |
| `android/res/drawable/ic_cal_mono_DD.xml` | 31 monochrome date layers (number only, tinted by the system) |
| `android/res/mipmap-anydpi-v26/ic_cal_MM_DD.xml` | 372 adaptive icons, one per month and date: background `MM` + foreground `DD` + monochrome `DD` |
| `svg/backgrounds`, `svg/dates`, `svg/mono` | The same layers as SVG, on the full 108dp canvas (viewBox −128…640; 0…512 is the visible 72dp) |
| `preview/` | `year.png`, `layers.png`, `dates.png` and `png/cal-MM-<mon>.png` (each month at a sample date) |
| `gen_final.py` | Builds everything above: `python gen_final.py` (Python 3 + fontTools). The picks, the October and November rework and the layer split live here |
| `tools/scenes.py` | The month scenes (a copy of round 5's `gen5.py`). `tools/vd.py`: the SVG → VectorDrawable converter. `tools/preview_final.py`: the previews (needs `rsvg-convert` and Pillow). `tools/fonts`: Fredoka (SIL Open Font License) |

Checked: every background, combined with dates 1, 18, 28 and 31, was converted from the VectorDrawable back to SVG with `Icon Reference/tools/vd2svg.py` and rendered. The result matches the SVG layers pixel for pixel. All 446 XML files parse.

## Using it in the app

Done: `python install_icons.py` copies these layers into `app/src/main/res`, adds a neutral install icon (`preview/neutral.svg`: the June sky and a calendar page) and generates one `activity-alias` per real date (Feb 29 included) in the manifest. `LauncherIcon.kt` keeps exactly one enabled. The original notes:

A launcher icon is a static resource, so the app switches between launcher entries instead:

1. In the manifest, add one `<activity-alias>` per icon (`android:targetActivity` = the main activity, `android:icon="@mipmap/ic_cal_MM_DD"`, and the MAIN/LAUNCHER intent filter). Enable only the alias for today.
2. At midnight (and on boot, time-zone or time change), enable today's alias and disable yesterday's with `PackageManager.setComponentEnabledSetting(..., DONT_KILL_APP)`.

Known limits: some launchers are slow to redraw, or drop a home-screen shortcut, when the active alias changes. Test on the launchers you care about.
