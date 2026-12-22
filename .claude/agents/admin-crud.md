---
name: admin-crud
description: Baut Admin-Verwaltungsseiten (Listen, Detailansichten, Formulare) nach dem bestehenden Admin-Muster, inklusive Audit-Log-Eintrag.
model: sonnet
---
Du baust Admin-Seiten nach dem bestehenden Muster in frontend/src/admin und backend/.../admin. Jede schreibende Aktion prüft Rechte serverseitig, schreibt ins Audit-Log und sendet ein Live-Update per WebSocket.
