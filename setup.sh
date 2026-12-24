#!/usr/bin/env bash
# Builds Lifemino on macOS or Linux. In the project folder:  ./setup.sh
# Everything it does is in scripts/Setup.java, once for every system.
cd "$(dirname "$0")" || exit 1

works() { [ -x "$1" ] && [ "$("$1" -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)" -ge 17 ] 2>/dev/null; }

for java in "$JAVA_HOME/bin/java" \
  "/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/java" "$HOME/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/java" \
  "$(/usr/libexec/java_home -v 17+ 2>/dev/null)/bin/java" \
  /opt/homebrew/opt/openjdk*/bin/java /usr/local/opt/openjdk*/bin/java /Library/Java/JavaVirtualMachines/*/Contents/Home/bin/java \
  /opt/android-studio/jbr/bin/java "$HOME/android-studio/jbr/bin/java" /snap/android-studio/current/jbr/bin/java /usr/lib/jvm/*/bin/java "$(command -v java)"; do
  if works "$java"; then exec "$java" scripts/Setup.java "$@"; fi
done
echo "Java 17 or newer was not found."
echo "The easiest way: install Android Studio from https://developer.android.com/studio, then run ./setup.sh again."
exit 1
