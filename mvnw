#!/bin/sh
# ----------------------------------------------------------------------------
# Maven Wrapper for EquipFlow
# ----------------------------------------------------------------------------

PRG="$0"
while [ -h "$PRG" ]; do
  ls=`ls -ld "$PRG"`
  link=`expr "$ls" : '.*-> \(.*\)$'`
  if expr "$link" : '/.*' > /dev/null; then
    PRG="$link"
  else
    PRG=`dirname "$PRG"`/"$link"
  fi
done
SAVED="`pwd`"
cd "`dirname \"$PRG\"`" >/dev/null
APPDIR="`pwd`"
cd "$SAVED" >/dev/null

DIST_DIR="$HOME/.m2/wrapper/dists/apache-maven-3.9.6-bin"
if [ -d "$DIST_DIR" ]; then
  for d in "$DIST_DIR"/*; do
    if [ -x "$d/apache-maven-3.9.6/bin/mvn" ]; then
      exec "$d/apache-maven-3.9.6/bin/mvn" "$@"
    fi
  done
fi

exec java -Dmaven.multiModuleProjectDirectory="$APPDIR" -cp "$APPDIR/.mvn/wrapper/maven-wrapper.jar" org.apache.maven.wrapper.MavenWrapperMain "$@"
