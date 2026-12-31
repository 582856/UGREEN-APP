# UGREEN-APP

**English** · [简体中文](./README.zh-CN.md)

UGREEN Photos and UGREEN Manga are standalone Android apps for browsing photos and reading comics on a UGREEN NAS. Each app opens directly to its library after you sign in. Both have their own package names and settings, so you can install them alongside UGREEN NAS.

## Download and install

Download either slim APK on a 64-bit ARM Android device, install it, and sign in to your NAS. You can install each app independently. [Release notes and SHA-256 checksums](https://github.com/582856/UGREEN-APP/releases/latest)

| Slim APK | Source | UGREEN NAS base | Package | Full → Slim | Reduction |
| --- | --- | --- | --- | ---: | ---: |
| [UGREEN Photos](https://github.com/582856/UGREEN-APP/releases/latest/download/ugphoto-slim.apk) | [Photos](./Photos/) | 1.22.0 (40565) | `dev.ugphoto.extracted` | 377.9 → 170.2 MB | 55.0% |
| [UGREEN Manga](https://github.com/582856/UGREEN-APP/releases/latest/download/ug-manga-1.23.0-slim.apk) | [Manga](./Manga/) | 1.23.0 (41461) | `zephyr.ugmanga` | 384.9 → 145.4 MB | 62.2% |

This is an unofficial community project. Both builds target `arm64-v8a`. Sizes compare the full and slim builds of each standalone app, using 1 MB = 1,000,000 bytes.

## UGREEN Photos

Sign in to your NAS, browse the gallery, smart categories, albums and folders, preview photos and videos, and upload or download files.

### What's new

- **Folder timelines.** Pinch in to switch from the standard grid to day, month and year views. Spread two fingers to zoom back in. Photos stay in a continuous grid as you switch views. Drag the right-hand scrollbar to jump to a day, month or year.
- **Folder preferences.** The app reopens your last folder and remembers each folder's view. Turn off global sorting under Settings → Customization → Sort settings to save a separate order for each folder. New folders can inherit their parent's order on the first visit.
- **Favorite paths.** Double-tap empty space in the gallery or a folder to open your shortcuts. Long-press a shortcut to rename or remove it, or drag to reorder. At the destination, Android Back returns to your previous location. The top-left arrow opens the parent folder.
- **Thumbnails.** Day, month and year views use rounded tiles. Each folder shows its name at the bottom left and its item count at the bottom right. The count matches the standard grid and may include videos. Empty folders show a default cover and a zero count.
- **Floating toolbars.** The home and preview screens use translucent floating bars. When you select multiple items, the action bar floats above the system navigation area. Its buttons follow the panel as you drag it. You can reorder or hide actions separately for selection and preview. Photo and video previews share one layout, with photo-only actions marked in the editor.
- **Uploads and previews.** Selecting a whole local album uploads its contents directly into the destination folder. Rotation is saved locally for display. Other fixes cover connection recovery, duplicate loading indicators, thumbnail refreshes and confirmation of deletion results.

## UGREEN Manga

Sign in to your NAS to browse the bookshelf, resume recent titles, explore the library and open book details. The full-screen reader supports chapter navigation, progress controls, and single- and double-page layouts.

### What's new

- **Two-pane tablet layout.** Open a title in landscape to keep the bookshelf on the left and show book details on the right. Switching titles preserves the shelf's scroll position. Reading opens full screen.
- **Adjustable divider.** On devices with Android activity embedding and draggable divider support, the shelf can occupy 35% to 65% of the available width. The app remembers the split. The two-pane layout requires a smallest width of at least 600 dp and at least 840 dp of available width in landscape.
- **Tablet navigation.** The Continue Reading card centers its cover, the detail header takes up less vertical space, and a compact floating bar animates between tabs.
- **Reading controls.** The progress slider, chapter list, page mode and settings move together to a side rail. The page counter is vertical. On supported Xiaomi devices, the rail follows your grip. It defaults to the right when no grip is detected or the sensor is unavailable.
- **Switch accounts.** The top-right exit action takes you back to the NAS sign-in screen.

## Credits

This project is independent of UGREEN. UGREEN software, trademarks and assets belong to their respective owners. Early work on the sign-in protocol drew on [UgPort](https://github.com/BlackHolesYvan/ugport). See the [third-party notice](./Photos/NOTICE.md) and [UgPort license](./Photos/UgPort-LICENSE).
