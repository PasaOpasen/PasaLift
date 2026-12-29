# Общее окружение сборки для gradlew и локальных команд.
# Кэш Gradle держим в домашнем каталоге: временный GRADLE_USER_HOME
# в песочнице агента каждый раз пустой и снова качает wrapper и библиотеки.
# У Pasa Lift свой каталог, чтобы сборка не делила daemon, wrapper
# и библиотеки с другими приложениями.

pasa_prefer_jdk17() {
    for candidate in \
        /usr/lib/jvm/java-17-temurin-jdk \
        /usr/lib/jvm/temurin-17-jdk \
        /usr/lib/jvm/java-17-openjdk
    do
        if [ -x "$candidate/bin/java" ]; then
            JAVA_HOME=$candidate
            export JAVA_HOME
            PATH="$JAVA_HOME/bin:$PATH"
            export PATH
            return 0
        fi
    done
    return 1
}

pasa_java_is_17() {
    _java_bin=$1
    [ -x "$_java_bin" ] || return 1
    _ver=$("$_java_bin" -version 2>&1)
    case "$_ver" in
        *'version "17.'*|*'version "17"'*) return 0 ;;
        *) return 1 ;;
    esac
}

if [ -n "${JAVA_HOME-}" ] && pasa_java_is_17 "$JAVA_HOME/bin/java"; then
    :
elif command -v java >/dev/null 2>&1 && pasa_java_is_17 "$(command -v java)"; then
    :
else
    pasa_prefer_jdk17 || true
fi

if [ -n "${HOME-}" ]; then
    PASA_LIFT_GRADLE_HOME=$HOME/.cache/pasa-lift/gradle
    PASA_LIFT_TMP=$HOME/.cache/pasa-lift/tmp

    GRADLE_USER_HOME=$PASA_LIFT_GRADLE_HOME
    export GRADLE_USER_HOME

    mkdir -p "$GRADLE_USER_HOME" "$PASA_LIFT_TMP" 2>/dev/null || true
    TMPDIR=$PASA_LIFT_TMP
    export TMPDIR
fi

if [ -n "${TMPDIR-}" ]; then
    GRADLE_OPTS="${GRADLE_OPTS:+$GRADLE_OPTS }-Djava.io.tmpdir=$TMPDIR -Dorg.sqlite.tmpdir=$TMPDIR"
    export GRADLE_OPTS
    JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:+$JAVA_TOOL_OPTIONS }-Djava.io.tmpdir=$TMPDIR -Dorg.sqlite.tmpdir=$TMPDIR"
    export JAVA_TOOL_OPTIONS
fi
