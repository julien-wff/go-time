# Android departures surface

## Direction contract
THESIS: A calm departure board with a route header that also switches between saved trips.
OWN-WORLD: Pale green ground, forest-green next-departure surface, lime line J marker and countdown, platform-native sans typography. Rows use one aligned timetable rhythm.
STORY: Open on the nearest saved departure zone or the last viewed trip. Tap the route header to choose another trip in a Material bottom sheet, then scan its next departure.
FIRST VIEWPORT: One tappable station and direction header with a swap icon aligned to the direction row, followed by the large Paris time, countdown and platform. The sheet uses spaced trip rows with line badges, optional names and a visible selected row. Refresh and the source timestamp sit beneath the departures.
RELIABILITY AND DENSITY: Countdown and estimate text require a fresh prediction and no request failure. Keep absolute times when those claims are hidden. Compact the fixed-route header so departures begin sooner; label the remaining board "Autres départs" to include earlier cancellations honestly.
FORM: Native single-column departures board. seed: none (unavailable). The Impeccable launcher and concept-seed both failed because their engine is unavailable within filesystem permissions. User explicitly requested no questions; direction chosen autonomously.
FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance
