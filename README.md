# STW (Spin The Wheel)

Build your own reward wheels for Minecraft survival and SMP servers.
For Fabric, Minecraft 26.4.

## Features
- Animated wheel with sounds
- Multiple wheels, each with its own rewards (up to 16), cost and cooldown
- Item rewards, including custom and modded items
- Timed effect rewards, including modded effects
- In-game editor, odds preview and tab completion

## Install
Needs Fabric Loader and Fabric API. Install STW on the server.
Players who also install it see the wheel; others get chat messages.
Admins need it installed to use the editor.

## Commands
| Command | What it does | Who |
|---|---|---|
| `/stw` | Spin the daily wheel | Everyone |
| `/stw <wheel>` | Spin another wheel | Everyone |
| `/stw odds [wheel]` | Show the chances | Everyone |
| `/stw create <wheel>` | New wheel | Admins |
| `/stw edit [wheel]` | Open the editor | Admins |
| `/stw delete <wheel>` | Remove a wheel | Admins |
| `/stw reload` | Re-read `config/stw.json` | Admins |

## Server rules
STW is free. Do not sell spins for real money, directly or through
purchasable items. Follow the Minecraft Usage Guidelines.

## License
LGPL-3.0-only. Copyright (C) 2026 j4tm. See `LICENSE` and `COPYING`.