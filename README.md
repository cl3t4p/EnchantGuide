# Enchantment Guide

Minecraft 1.20.1, Forge 47. A book that explains every enchantment, vanilla and modded, in English and Italian.
Needed on the server and on every client (it adds an item).

- Get it: book + lapis lazuli in the crafting grid, or the Tools tab in creative. There is also a key, "Open the Enchantment Guide", with nothing set by default.
- Left page: search (names, texts, mods and item types, in both languages) and three filters: mod, item type, one of your own items.
- Right page: what it does, every level, how to get it, how to upgrade it, which items it goes on, what it clashes with (click to jump there).
- Buttons at the top right: back, `?` (how enchanting works), EN/IT. It starts in the game's language.
- Keys: arrows change the enchantment, Enter opens the first result, Page Up/Down scroll, right-click clears the search.

Read live from the game: enchantments, highest level, rarity, items, clashes, costs. New mods show up by themselves with the mod's own description.
Written by hand in `art/make_lang.py`: texts and numbers per level, from the mods' code and the Foggia-RPG settings of December 2026.
Change them there and run `python3 art/make_lang.py`, or override the lang files with a resource pack.

Build: `./gradlew build`, or `./build-light.sh` (no Gradle, under 1 GB, works while Minecraft is open). The jar is in `build/libs`.
