#!/bin/sh

set -e

APP_DIR="$1/build/dist/$3.app"
ARCHIVE="$TMPDIR/notarization.zip"

ENTITLEMENTS="$1/mac_app/Entitlements.plist"
MAIN_EXECUTABLE="$APP_DIR/Contents/MacOS/$(/usr/libexec/PlistBuddy -c 'Print :CFBundleExecutable' "$APP_DIR/Contents/Info.plist")"

sign() {
    codesign -vvv --entitlements "$ENTITLEMENTS" --options=runtime --force --strict --sign "$MACOS_DEVELOPER_ID_APPLICATION_CERTIFICATE_NAME" "$1"
}

# Sign all nested Mach-O binaries first. Only actual binaries are signed, other files are covered by the bundle seal.
# Signing non-binaries would store the signature in extended attributes, which are easily lost or altered.
# The main executable is excluded here as signing it implicitly seals the whole bundle.
echo "Signing nested binaries"
find "$APP_DIR/Contents" -type f ! -path "$MAIN_EXECUTABLE" -print | while IFS= read -r f; do
    if file -b "$f" | grep -q "Mach-O"; then
        sign "$f"
    fi
done

# Seal the bundle last, after all nested code has been signed.
# If anything is signed after this, the bundle seal no longer matches, and macOS might refuse to launch the app
echo "Signing app bundle"
sign "$APP_DIR"

echo "Verifying app bundle signature"
codesign --verify --deep --strict --verbose=2 "$APP_DIR"

echo "Create keychain profile"
xcrun notarytool store-credentials "notarytool-profile" --apple-id "$MACOS_NOTARIZATION_APPLE_ID" --team-id "$MACOS_NOTARIZATION_TEAM_ID" --password "$MACOS_NOTARIZATION_APP_SPECIFIC_PASSWORD"

# We can't notarize an app bundle directly, but we need to compress it as an archive.
# Therefore, we create a zip file containing our app bundle, so that we can send it to the
# notarization service

echo "Creating temp notarization archive"
ditto -c -k --sequesterRsrc --keepParent "$APP_DIR" "$ARCHIVE"

# Here we send the notarization request to the Apple's Notarization service, waiting for the result.
# This typically takes a few seconds inside a CI environment, but it might take more depending on the App
# characteristics. Visit the Notarization docs for more information and strategies on how to optimize it if
# you're curious

set +e

# This is unreliable, so retry
SUCCESS=false
for i in {1..5} ; do
    echo "Notarize app (try $i)"
    OUTPUT=$(xcrun notarytool submit "$ARCHIVE" --keychain-profile "notarytool-profile" --wait)
    echo "$OUTPUT"
    ID=$(echo "$OUTPUT" | grep -o -i -E '[0-9A-F]{8}-[0-9A-F]{4}-[4][0-9A-F]{3}-[89AB][0-9A-F]{3}-[0-9A-F]{12}' | head -1)
    echo "Submission ID is $ID"
    if [ -n "$ID" ]; then
        sleep 15
        xcrun notarytool log "$ID" --keychain-profile "notarytool-profile"
    fi
    if echo "$OUTPUT" | grep -q -E "status: Accepted"; then
        SUCCESS=true
        break;
    fi
    # A rejected submission will not be accepted on a retry
    if echo "$OUTPUT" | grep -q -E "status: (Invalid|Rejected)"; then
        break;
    fi
done

if [ "$SUCCESS" != true ]; then
    echo "Notarization failed"
    exit 1
fi

set -e

# Finally, we need to "attach the staple" to our executable, which will allow our app to be
# validated by macOS even when an internet connection is not available.
echo "Attach staple"
xcrun stapler staple "$APP_DIR"

echo "Verifying Gatekeeper assessment"
codesign --verify --deep --strict --verbose=2 "$APP_DIR"
spctl --assess --type execute -vvv "$APP_DIR"