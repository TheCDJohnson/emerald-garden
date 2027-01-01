#!/bin/sh
# Puts Emerald Garden into the menu of your desktop, where Steam's "Add a Non-Steam Game" finds it too. Run it again after moving the folder.
here=$(cd "$(dirname "$0")" && pwd) || exit 1
to=${XDG_DATA_HOME:-$HOME/.local/share}/applications
mkdir -p "$to" || exit 1
cat > "$to/emerald-garden.desktop" <<END
[Desktop Entry]
Type=Application
Name=Emerald Garden
Comment=Run. Collect. Raise.
Exec="$here/emerald-garden"
Icon=$here/icon.png
Terminal=false
Categories=Game;
END
echo "Emerald Garden is in your menu, under Games."
