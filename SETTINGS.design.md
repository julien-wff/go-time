# Android saved journey settings

## Direction contract

THESIS: Configure one familiar journey without distracting from the departure board. This is an Operate surface, with native Material structure and the existing forest-green visual system.

OWN-WORLD: Inherit DESIGN.md's pale green background, semantic light/dark colors, native typography, 24dp margins and restrained dividers. Reuse the line badge, allowing longer line numbers and accessible contrast.

STORY: Open settings, choose a transport type, then the line, departure stop and exact main terminus, then save. Preserve the active journey until persistence succeeds. Line changes clear the stop and direction; stop changes clear the direction. Saving a changed journey refreshes the board immediately.

FIRST VIEWPORT: Back navigation and "Paramètres", then "Mon trajet", three labeled selection rows, a short explanation of exact-terminus filtering, and one filled "Enregistrer" button. The line row opens a native list of transport types, followed by a searchable line picker restricted to that type. Search pickers replace the form and expose loading, empty and retry states. Back from lines returns to transport types; another Back restores the form.

FORM: A single scrolling native settings column with subordinate searchable pickers. seed: none (pinned); approved sequence: “line → departure station or stop → exact terminus”. Keep scalable text, 48dp targets, safe drawing and keyboard insets. Back from a picker restores the form; Back from the form discards its draft.

FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance


## Departure notification extension

Below the journey form, a separate native Material section exposes one whole-row monitoring switch. It applies immediately to the saved journey and never saves the journey draft. Supporting copy explains session lifetime and Now Bar availability. Permission recovery uses standard system settings links. One notification combines native shade/capsule rendering with a Samsung custom expanded lock-screen card; no style selector is needed. Legacy style values are ignored while retaining the saved journey and boot-bound session. The section inherits the existing colors, typography, safe insets and 48dp touch targets; no design-system replacement is introduced.

The Notifications section also exposes **Compte à rebours avant de partir**, with the short supporting copy **Au travail, afficher le temps avant de partir.** It is independent of monitoring, remains visible beside the active automatic-session panel, and stays saved across session termination and reboot. Saving uses the existing immediate-persistence/error behavior; it does not request location or notification permission.
