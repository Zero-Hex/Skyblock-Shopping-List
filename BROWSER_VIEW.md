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

## Safety

- Off by default.
- Listens on 127.0.0.1 only, so no other computer can open it.
- Answers GET for `/` and `/data.json` only; it never changes anything in the game or talks to Hypixel.
- Turns away requests whose Host isn't 127.0.0.1, localhost or [::1] on its port, and sends no CORS headers, so
  other websites open in the same browser can't read the list.
- The data holds item names and counts only: no profile id, player name or file path.

## Needs

The JDK's built-in HTTP server (module `jdk.httpserver`). Most Java runtimes have it; if yours doesn't, the view
stays off and `latest.log` says why.
