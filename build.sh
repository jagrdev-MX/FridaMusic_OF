#!/bin/bash
set -e

# BSD sed needs an empty backup suffix; GNU sed does not.
sed_in_place() {
    if [[ "$OSTYPE" == darwin* ]]; then
        sed -i '' "$@"
    else
        sed -i "$@"
    fi
}

# build defaults
BUILD_ATTEMPT_FILE=".build_number"
if [ ! -f "$BUILD_ATTEMPT_FILE" ]; then
    echo "841" > "$BUILD_ATTEMPT_FILE"
fi

FLAVOR="foss"
VARIANT="debug"
INSTALL_ON_DEVICES=false
PACKAGE_STYLE="universal"
CHANGE_VERSION=""
SKIP_BUILD=false
PUBLISH_RELEASE=false
CHANGELOG_TEXT=""
CUSTOM_BUILD_INFO=""
IS_CUSTOM_BUILD=false
NIGHTLY_NUMBER=""
GH_BUILD=false
GH_TARGET="release-arm64"

BETA_NOTICE_FILE="app/src/main/kotlin/com/mochyy/mochymusic/ui/screens/beta/BetaNoticeScreen.kt"

cleanup() {
    # a nightly's fourth number only lives for its own build
    if [ -n "$NIGHTLY_NUMBER" ] && [ -n "$BASE_VERSION" ] && [ -n "$BUILD_ATTEMPT" ]; then
        sed_in_place "s/versionName = \".*\"/versionName = \"$BASE_VERSION build#$BUILD_ATTEMPT\"/g" app/build.gradle.kts
    fi
    if [ "$IS_CUSTOM_BUILD" = true ]; then
        echo ""
        echo "Restoring original build files after custom build..."
        [ -f app/build.gradle.kts.bak ] && mv app/build.gradle.kts.bak app/build.gradle.kts
        [ -f "$BETA_NOTICE_FILE.bak" ] && mv "$BETA_NOTICE_FILE.bak" "$BETA_NOTICE_FILE"
        [ -f "$BUILD_ATTEMPT_FILE.bak" ] && mv "$BUILD_ATTEMPT_FILE.bak" "$BUILD_ATTEMPT_FILE"
        echo "Original build files successfully restored."
    fi
}
trap cleanup EXIT INT TERM

# builds on github actions with the real keys instead of on this mac, then pulls the apk into apk-generated/github
gh_build() {
    local repo="realidkroo/Mochy-Music"
    if ! command -v gh > /dev/null; then
        echo "The GitHub CLI (gh) isn't installed, so there's no way to start the build."
        exit 1
    fi
    # the repo owner's login can start runs and read artifacts, whichever gh account is active
    local token
    token=$(gh auth token --user "${MOCHY_GH_USER:-realidkroo}" 2> /dev/null) || token=""
    [ -n "$token" ] && export GH_TOKEN="$token"

    # github builds what's pushed, so say when this mac has more than that
    local branch ahead
    branch=$(git rev-parse --abbrev-ref HEAD)
    git fetch -q origin "$branch" 2> /dev/null || true
    ahead=$(git rev-list --count "origin/$branch..HEAD" 2> /dev/null || echo "?")
    if [ "$ahead" != "0" ]; then
        echo "Heads up: $ahead commit(s) on $branch aren't pushed, so GitHub builds origin/$branch without them."
    fi
    if ! git diff --quiet HEAD 2> /dev/null; then
        echo "Heads up: uncommitted changes here won't be in the GitHub build."
    fi

    # run ids only go up, so the newest one before asking tells the new run apart
    local before run_id=""
    before=$(gh run list -R "$repo" --workflow release.yml -L 1 --json databaseId --jq '.[0].databaseId // 0')
    echo "Starting a $GH_TARGET build on GitHub from $branch..."
    gh workflow run release.yml -R "$repo" --ref "$branch" -f build="$GH_TARGET"
    for _ in $(seq 1 30); do
        run_id=$(gh run list -R "$repo" --workflow release.yml -L 1 --json databaseId --jq ".[0].databaseId // 0")
        [ "$run_id" -gt "$before" ] && break
        run_id=""
        sleep 2
    done
    if [ -z "$run_id" ]; then
        echo "The GitHub run didn't show up, have a look at https://github.com/$repo/actions"
        exit 1
    fi

    echo "Building on GitHub, this takes about 15 minutes: https://github.com/$repo/actions/runs/$run_id"
    if ! gh run watch "$run_id" -R "$repo" --interval 30 --exit-status > /dev/null; then
        echo "The GitHub build failed: https://github.com/$repo/actions/runs/$run_id"
        exit 1
    fi

    # kept out of apk-generated itself, so -commit never publishes a downloaded apk by accident
    local dir="apk-generated/github"
    local tmp="$dir/run-$run_id"
    rm -rf "$tmp"
    mkdir -p "$dir"
    gh run download "$run_id" -R "$repo" -D "$tmp"
    local apk artifact
    apk=$(find "$tmp" -name "*.apk" | head -n 1)
    if [ -z "$apk" ]; then
        echo "The run finished but had no apk to download."
        exit 1
    fi
    artifact=$(basename "$(dirname "$apk")")
    mv "$apk" "$dir/$artifact.apk"
    rm -rf "$tmp"
    echo "Downloaded $dir/$artifact.apk"

    if [ "$INSTALL_ON_DEVICES" = true ]; then
        local package="com.mochy.mochymusic"
        [ "$GH_TARGET" = "debug-arm64" ] && package="com.mochy.mochymusic.debug"
        local devices
        devices=$(adb devices | grep -v "^List" | grep -w "device" | cut -f1)
        if [ -z "$devices" ]; then
            echo "No devices connected to install."
            return
        fi
        echo "$devices" | while IFS= read -r device; do
            [ -z "$device" ] && continue
            echo "Installing $artifact on device '$device'..."
            adb -s "$device" install -r "$dir/$artifact.apk"
            adb -s "$device" shell monkey -p "$package" -c android.intent.category.LAUNCHER 1
        done
    fi
}

# parse build arguments
while [[ "$#" -gt 0 ]]; do
    case $1 in
        -h|--help)
            echo "Usage: ./build.sh [OPTIONS]"
            echo ""
            echo "Options:"
            echo "  -h, --help               Show this help message and exit"
            echo "  --debug                  Build the debug version of the app (default)"
            echo "  --release                Build the release version of the app"
            echo "  -fd, --fdroid            Build F-Droid compliant flavor (strips self-update permission)"
            echo "  -i                       Install the app on all connected devices via ADB and auto-launch"
            echo "  -I, --install-only       Install/publish existing compiled APK without compiling"
            echo "                           (Works with --debug, --release, or -commit)"
            echo "  -a                       Build all package styles (arm64, armeabi, x86, x86_64, universal)."
            echo "                           If omitted, defaults to building only the universal APK."
            echo "  -cc                      Build arm64 and universal package styles."
            echo "  -c <version>             Change the base app version (e.g., -c 6.0.2)"
            echo "  -g <date,ver,attempt>    Temporarily scope custom build date, version, and attempt number,"
            echo "                           then automatically restore original files when done."
            echo "                           Format: -g \"2026-08-12,6.0.2,999\" or -g \"date,ver,attempt\""
            echo "  -commit <changelog>,     Publish release to GitHub 'dev' tag with the given changelog"
            echo "  --commit <changelog>"
            echo "  -n, --nightly <number>   Build a nightly: version becomes <base>.<number> (e.g. 8.3.2.4), and"
            echo "                           -commit publishes it as a GitHub prerelease that only the nightly"
            echo "                           channel picks up. Count up from the release it's built on."
            echo "  -k, --kill               Kill all active Gradle daemons and build processes and exit"
            echo "  -gh                      Build on GitHub Actions with the real keys instead of on this Mac,"
            echo "                           then download the apk into apk-generated/github (add -i to install it)."
            echo "                           GitHub builds what's pushed. Pick what to build with one of:"
            echo "  -releasearm                signed release arm64 apk (the default for -gh)"
            echo "  -debugarm                  debug arm64 apk, signed with this Mac's debug key"
            echo "  -releaseuniversal          signed release universal apk"
            echo ""
            echo "Examples:"
            echo "  ./build.sh --debug -i                              # Build debug universal APK & install"
            echo "  ./build.sh --debug -i -g \"2026-08-12,6.0.2,999\"  # Temp custom build date, ver & attempt & restore"
            echo "  ./build.sh --release -a                            # Build release for all architectures (self-updating)"
            echo "  ./build.sh --release -cc                           # Build release arm64 and universal APKs"
            echo "  ./build.sh -fd --release -a                        # Build F-Droid release for all architectures"
            echo "  ./build.sh --release -a -commit \"lyrics fix\"       # Build all & publish to GitHub dev tag"
            echo "  ./build.sh --install-only --release -commit \"notes\" # Publish existing release APKs"
            echo "  ./build.sh --release -cc -n 4 -commit \"notes\"    # Build and publish nightly <base>.4"
            echo "  ./build.sh -k                                      # Kill all active build processes"
            echo "  ./build.sh -gh -releasearm                         # Signed release arm64 apk built on GitHub"
            echo "  ./build.sh -gh -debugarm -i                        # Debug arm64 from GitHub, installed on the phone"
            exit 0
            ;;
        --debug) VARIANT="debug" ;;
        --release) VARIANT="release" ;;
        -fd|--fdroid) FLAVOR="fdroid" ;;
        -i) INSTALL_ON_DEVICES=true ;;
        -I|--install-only|--no-compile|--no-build)
            SKIP_BUILD=true
            ;;
        -a) PACKAGE_STYLE="all" ;;
        -cc) PACKAGE_STYLE="arm64-universal" ;;
        -c)
            CHANGE_VERSION="$2"
            shift
            ;;
        -g|--custom-build)
            CUSTOM_BUILD_INFO="$2"
            shift
            ;;
        -commit|--commit|-m|--publish)
            PUBLISH_RELEASE=true
            CHANGELOG_TEXT="$2"
            shift
            ;;
        -n|--nightly)
            NIGHTLY_NUMBER="$2"
            if ! [[ "$NIGHTLY_NUMBER" =~ ^[0-9]+$ ]] || [ "$NIGHTLY_NUMBER" -lt 1 ]; then
                echo "A nightly needs a number from 1 up, like -n 4"
                exit 1
            fi
            shift
            ;;
        -gh|--github) GH_BUILD=true ;;
        -releasearm) GH_BUILD=true; GH_TARGET="release-arm64" ;;
        -debugarm) GH_BUILD=true; GH_TARGET="debug-arm64" ;;
        -releaseuniversal) GH_BUILD=true; GH_TARGET="release-universal" ;;
        -k|--kill)
            echo "Stopping all Gradle daemons and killing active build processes..."
            ./gradlew --stop 2>/dev/null || true
            pkill -9 -f "GradleDaemon" 2>/dev/null || true
            pkill -9 -f "gradlew" 2>/dev/null || true
            echo "All build processes successfully killed."
            exit 0
            ;;
        *) echo "Unknown parameter passed: $1"; exit 1 ;;
    esac
    shift
done

if [ "$GH_BUILD" = true ]; then
    gh_build
    exit 0
fi

if [ "$SKIP_BUILD" = false ]; then
    # configure custom build
    if [ -n "$CUSTOM_BUILD_INFO" ]; then
        IS_CUSTOM_BUILD=true
        CUSTOM_DATE=$(echo "$CUSTOM_BUILD_INFO" | cut -d',' -f1)
        CUSTOM_VER=$(echo "$CUSTOM_BUILD_INFO" | cut -d',' -f2)
        CUSTOM_ATTEMPT=$(echo "$CUSTOM_BUILD_INFO" | cut -d',' -f3)

        echo "Backup original configuration files for custom build scope..."
        cp app/build.gradle.kts app/build.gradle.kts.bak
        [ -f "$BETA_NOTICE_FILE" ] && cp "$BETA_NOTICE_FILE" "$BETA_NOTICE_FILE.bak"
        cp "$BUILD_ATTEMPT_FILE" "$BUILD_ATTEMPT_FILE.bak"
    fi

    # increment build attempt
    if [ -n "$CUSTOM_ATTEMPT" ]; then
        BUILD_ATTEMPT="$CUSTOM_ATTEMPT"
    else
        BUILD_ATTEMPT=$(cat "$BUILD_ATTEMPT_FILE")
        BUILD_ATTEMPT=$((BUILD_ATTEMPT + 1))
        echo "$BUILD_ATTEMPT" > "$BUILD_ATTEMPT_FILE"
    fi

    echo "Starting build #$BUILD_ATTEMPT for flavor: $FLAVOR ($VARIANT)..."

    # apply version override
    if [ -n "$CUSTOM_VER" ]; then
        CHANGE_VERSION="$CUSTOM_VER"
    fi

    if [ -n "$CHANGE_VERSION" ]; then
        echo "Changing base app version to $CHANGE_VERSION..."
        sed_in_place "s/versionName = \".*\"/versionName = \"$CHANGE_VERSION\"/g" app/build.gradle.kts
    fi

    # read base version
    BASE_VERSION=$(grep 'versionName =' app/build.gradle.kts | head -n 1 | sed 's/.*versionName = "\(.*\)".*/\1/' | sed 's/ build#.*//')

    # update version name, a nightly gets its fourth number for this build only (cleanup puts it back)
    VERSION_LABEL="$BASE_VERSION"
    GRADLE_FLAGS=""
    if [ -n "$NIGHTLY_NUMBER" ]; then
        VERSION_LABEL="$BASE_VERSION.$NIGHTLY_NUMBER"
        GRADLE_FLAGS="-Pnightly=true"
        echo "Building nightly $VERSION_LABEL..."
    fi
    sed_in_place "s/versionName = \".*\"/versionName = \"$VERSION_LABEL build#$BUILD_ATTEMPT\"/g" app/build.gradle.kts

    # update beta notice
    if [ -f "$BETA_NOTICE_FILE" ]; then
        NOTICE_TITLE="mochy build #$BUILD_ATTEMPT $VARIANT"
        if [ -n "$CUSTOM_DATE" ]; then
            NOTICE_TITLE="mochy build #$BUILD_ATTEMPT $VARIANT ($CUSTOM_DATE)"
        fi
        sed_in_place -e "s/text = \"Mochy DEV PREV\"/text = \"$NOTICE_TITLE\"/g" "$BETA_NOTICE_FILE"
        sed_in_place -e "s/text = \"mochy build #[0-9]* .*\"/text = \"$NOTICE_TITLE\"/g" "$BETA_NOTICE_FILE"
        sed_in_place -e "s/text = \"[0-9]*\.[0-9]*\.[0-9]*DEV\"/text = \"$BASE_VERSION build#$BUILD_ATTEMPT\"/g" "$BETA_NOTICE_FILE"
        sed_in_place -e "s/text = \"[0-9]*\.[0-9]*\.[0-9]* build#[0-9]*\"/text = \"$BASE_VERSION build#$BUILD_ATTEMPT\"/g" "$BETA_NOTICE_FILE"
    fi

    # select gradle task
    CAP_FLAVOR="$(tr '[:lower:]' '[:upper:]' <<< ${FLAVOR:0:1})${FLAVOR:1}"
    CAP_VARIANT="$(tr '[:lower:]' '[:upper:]' <<< ${VARIANT:0:1})${VARIANT:1}"

    if [ "$PACKAGE_STYLE" == "all" ]; then
        echo "Building ALL $FLAVOR package styles for $VARIANT..."
        TASK=":app:assembleArm64${CAP_FLAVOR}${CAP_VARIANT} :app:assembleArmeabi${CAP_FLAVOR}${CAP_VARIANT} :app:assembleX86${CAP_FLAVOR}${CAP_VARIANT} :app:assembleX86_64${CAP_FLAVOR}${CAP_VARIANT} :app:assembleUniversal${CAP_FLAVOR}${CAP_VARIANT}"
    elif [ "$PACKAGE_STYLE" == "arm64-universal" ]; then
        echo "Building arm64 and universal $FLAVOR package styles for $VARIANT..."
        TASK=":app:assembleArm64${CAP_FLAVOR}${CAP_VARIANT} :app:assembleUniversal${CAP_FLAVOR}${CAP_VARIANT}"
    else
        echo "Building universal $FLAVOR package style for $VARIANT..."
        TASK="assembleUniversal${CAP_FLAVOR}${CAP_VARIANT}"
    fi

    # run gradle build
    ./gradlew $TASK $GRADLE_FLAGS

    # clean old apks
    OUTPUT_DIR="apk-generated"
    mkdir -p "$OUTPUT_DIR"
    rm -f "$OUTPUT_DIR"/*-${VARIANT}.apk 2>/dev/null || true
    find app/build/outputs/apk -name "*${FLAVOR}*-$VARIANT.apk" -exec cp {} "$OUTPUT_DIR/" \;
    echo "Copied $FLAVOR $VARIANT APKs to $OUTPUT_DIR/"
else
    echo "Skipping compilation (--install-only/--no-compile requested for $VARIANT variant)..."
    BUILD_ATTEMPT=$(cat "$BUILD_ATTEMPT_FILE")
    BASE_VERSION=$(grep 'versionName =' app/build.gradle.kts | head -n 1 | sed 's/.*versionName = "\(.*\)".*/\1/' | sed 's/ build#.*//')
    VERSION_LABEL="$BASE_VERSION"
    [ -n "$NIGHTLY_NUMBER" ] && VERSION_LABEL="$BASE_VERSION.$NIGHTLY_NUMBER"
fi

# publish github release
if [ "$PUBLISH_RELEASE" = true ]; then
    echo "Preparing GitHub release on 'dev' tag..."
    OUTPUT_DIR="apk-generated"
    mkdir -p "$OUTPUT_DIR"

    # format apk names
    format_apk() {
        local src_pattern="$1"
        local dest_name="$2"
        local src_file=$(find app/build/outputs/apk "$OUTPUT_DIR" -name "$src_pattern" 2>/dev/null | head -n 1)
        if [ -n "$src_file" ] && [ -f "$src_file" ]; then
            cp "$src_file" "$OUTPUT_DIR/$dest_name"
            echo "Prepared $dest_name"
        fi
    }

    format_apk "*universal-${FLAVOR}-release.apk" "mochy-$VERSION_LABEL-universal.apk"
    format_apk "*arm64-${FLAVOR}-release.apk" "mochy-$VERSION_LABEL-arm64-v8a.apk"
    format_apk "*armeabi-${FLAVOR}-release.apk" "mochy-$VERSION_LABEL-armeabi-v7a.apk"
    format_apk "*x86_64-${FLAVOR}-release.apk" "mochy-$VERSION_LABEL-x86_64.apk"
    format_apk "*x86-${FLAVOR}-release.apk" "mochy-$VERSION_LABEL-x86.apk"

    if [ -z "$CHANGELOG_TEXT" ]; then
        CHANGELOG_TEXT="mochy $VERSION_LABEL ($BUILD_ATTEMPT)"
    fi

    # a nightly is its own prerelease, tagged by its version, so the app's nightly channel can tell them apart
    if [ -n "$NIGHTLY_NUMBER" ]; then
        TAG="nightly-$VERSION_LABEL"
        TITLE="Mochy $VERSION_LABEL nightly ($BUILD_ATTEMPT)"
        echo "Publishing nightly prerelease: '$TITLE'..."
        git tag -f "$TAG" main 2>/dev/null || true
        git push -f origin "$TAG" 2>/dev/null || true
        if gh release view "$TAG" >/dev/null 2>&1; then
            gh release edit "$TAG" --title "$TITLE" --notes "$CHANGELOG_TEXT" --prerelease
            gh release upload "$TAG" "$OUTPUT_DIR"/mochy-"$VERSION_LABEL"-*.apk --clobber
        else
            gh release create "$TAG" "$OUTPUT_DIR"/mochy-"$VERSION_LABEL"-*.apk --title "$TITLE" --notes "$CHANGELOG_TEXT" --prerelease
        fi
        echo "Nightly published to https://github.com/realidkroo/Mochy-Music/releases/tag/$TAG"
        PUBLISH_RELEASE=false
    fi
fi

if [ "$PUBLISH_RELEASE" = true ]; then
    # update dev tag
    echo "Updating git tag 'dev' on main..."
    git tag -f dev main 2>/dev/null || true
    git push -f origin dev 2>/dev/null || true

    TITLE="mochy $BASE_VERSION ($BUILD_ATTEMPT)"
    echo "Publishing GitHub release: '$TITLE'..."

    if gh release view dev >/dev/null 2>&1; then
        gh release edit dev --title "$TITLE" --notes "$CHANGELOG_TEXT" --prerelease
        gh release upload dev "$OUTPUT_DIR"/mochy-"$BASE_VERSION"-*.apk --clobber
    else
        gh release create dev "$OUTPUT_DIR"/mochy-"$BASE_VERSION"-*.apk --title "$TITLE" --notes "$CHANGELOG_TEXT" --prerelease
    fi

    echo "Release successfully published to https://github.com/realidkroo/Mochy-Music/releases/tag/dev"
fi

# install and launch
if [ "$INSTALL_ON_DEVICES" = true ]; then
    # find output apks
    APK_PATH=$(find app/build/outputs/apk -name "*${PACKAGE_STYLE}*${FLAVOR}*${VARIANT}.apk" 2>/dev/null | head -n 1)
    
    if [ -z "$APK_PATH" ]; then
        APK_PATH=$(find app/build/outputs/apk -name "*${FLAVOR}*${VARIANT}.apk" 2>/dev/null | head -n 1)
    fi

    if [ -z "$APK_PATH" ]; then
        APK_PATH=$(find apk-generated -name "*${FLAVOR}*${VARIANT}.apk" 2>/dev/null | head -n 1)
    fi
    
    if [ -z "$APK_PATH" ]; then
        echo "Error: No existing $FLAVOR $VARIANT APK found to install!"
    else
        DEVICES=$(adb devices | grep -v "^List" | grep -w "device" | cut -f1)
        
        PACKAGE_NAME="com.mochy.mochymusic"
        if [ "$VARIANT" == "debug" ]; then
            PACKAGE_NAME="com.mochy.mochymusic.debug"
        elif [ "$VARIANT" == "profileable" ]; then
            PACKAGE_NAME="com.mochy.mochymusic.profileable"
        fi

        if [ -z "$DEVICES" ]; then
            echo "No devices connected to install."
        else
            echo "$DEVICES" | while IFS= read -r DEVICE; do
                [ -z "$DEVICE" ] && continue
                echo "Installing $APK_PATH on device '$DEVICE'..."
                adb -s "$DEVICE" install -r "$APK_PATH"
                echo "Launching $PACKAGE_NAME ($VARIANT) on device '$DEVICE'..."
                adb -s "$DEVICE" shell monkey -p "$PACKAGE_NAME" -c android.intent.category.LAUNCHER 1
            done
        fi
    fi
fi
