# Browser view

An optional page that shows the shopping list, Craftable and Total outside the game, for a second screen. It is off
until you turn it on.

## Use it

1. In game, turn it on: Settings > Advanced > Browser view, or `/ssl web on`.
2. Open `http://127.0.0.1:8765/` in a browser. `/ssl web` prints the address and whether it is running.
3. For a pop-out window, open the page in Edge or Chrome and use "Install as app" (Edge: Apps > Install this site
   as an app; Chrome: Cast, save and share > Install page as app). It then opens in its own window with no browser bar.

The page checks for changes about once a second. Click ▶ / ▼ to fold rows, and the List / Craftable / Total
buttons to hide panels; both are remembered by the browser.

- **Banners** (on by default): a banner at the top when a line is completed, meaning nothing is missing for it any
  more (you hold it, or can craft it from what you hold). Ingredient rows show as "Line completed"; list entries show the mod's own Achieved / Ready to craft notices, even when an entry is removed
  on completion and even if those notices are Off in game. Banners stay until you click them (the oldest goes once there are more than 6). Ticking Banners shows a sample one.
- **Hide completed** (off by default): leaves out done rows (and what's under them) on the page. The HUD has its own
  setting for this, Settings > Rows > Hide finished rows.

## Add recipes from the page

The List panel has a search box: start typing, pick a recipe from the suggestions (the same names as the in-game
picker), set the amount and press Add. It goes through the mod exactly like picking it in the menu: it raises the
amount if the recipe is already on the list, and the list limit (Settings) still applies. If the game was restarted
since the page loaded, reload the page before adding.

## Safety

- Off by default.
- Listens on 127.0.0.1 only, so no other computer can open it.
- Reads: `/`, `/data.json` and `/recipes.json`. The one change it takes is `POST /add` (a recipe and an amount for
  your shopping list); it never sends anything to Hypixel, never sends chat or commands, and does nothing else in
  the game.
- An add needs a random code the mod makes fresh each launch and keeps only in memory. Only the page itself is given
  it, inside its HTML, which other websites can't read. Adds from another site's page are also refused by their
  Origin, and the custom header they would need is blocked by the browser before anything is sent. Programs already
  running on your own PC could still reach it, as they can reach your files.
- Turns away requests whose Host isn't 127.0.0.1, localhost or [::1] on its port, and sends no CORS headers, so
  other websites open in the same browser can't read the list.
- The data holds item names and counts only: no profile id, player name or file path.

## Needs

The JDK's built-in HTTP server (module `jdk.httpserver`). Most Java runtimes have it; if yours doesn't, the view
stays off and `latest.log` says why.
