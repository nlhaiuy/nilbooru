#!/bin/sh
# Gradle wrapper launcher
set -e
APP_HOME=$(cd "$(dirname "$0")" && pwd)
if [ -n "$JAVA_HOME" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    JAVA="$JAVA_HOME/bin/java"
else
    JAVA="java"
fi
exec "$JAVA" -jar "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" "$@"
