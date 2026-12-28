# The name and the look

The code of RESOLVE is free under the [GPL-3.0](LICENSE). The name RESOLVE, the wordmark and the mark (the ring of light in glass) are not part of that licence. They belong to Nova Pixel Studios.

You can use them to talk about this app: in a review, a tutorial, a link, or a list of apps.

If you publish a changed version, give it another name and another icon, so nobody mistakes it for this one. The files to change:

- `app/src/main/res/mipmap-*` and `app/src/main/res/drawable/ic_*` for the icons
- `design/src/main/res/drawable-nodpi/mark.webp` for the mark on the About page
- `label` and `applicationId` in `app/build.gradle.kts`
- `alarm/src/main/res/drawable/ic_stat_resolve.xml` for the icon in the status bar
