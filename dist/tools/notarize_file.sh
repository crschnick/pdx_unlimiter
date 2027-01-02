#!/bin/sh

set -e

# The pkg or dmg to notarize
FILE="$1"

echo "Create keychain profile"
xcrun notarytool store-credentials "notarytool-profile" --apple-id "$MACOS_NOTARIZATION_APPLE_ID" --team-id "$MACOS_NOTARIZATION_TEAM_ID" --password "$MACOS_NOTARIZATION_APP_SPECIFIC_PASSWORD"

# Here we send the notarization request to the Apple's Notarization service, waiting for the result.
# This typically takes a few seconds inside a CI environment, but it might take more depending on the App
# characteristics. Visit the Notarization docs for more information and strategies on how to optimize it if
# you're curious

set +e

# This is unreliable, so retry
SUCCESS=false
for i in {1..5} ; do
    echo "Notarize $FILE (try $i)"
    OUTPUT=$(xcrun notarytool submit "$FILE" --keychain-profile "notarytool-profile" --wait)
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

# Finally, we need to "attach the staple" to our executable, which will allow our app to be
# validated by macOS even when an internet connection is not available.
echo "Attach staple"
xcrun stapler staple "$FILE"