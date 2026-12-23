#!/bin/bash
set -e
APP=$(cd "$(dirname "$0")" && pwd)
SDK=${ANDROID_SDK_ROOT:-$HOME/android-sdk}
BT=$SDK/build-tools/36.0.0
PLAT=$SDK/platforms/android-36/android.jar
if [ -n "$JAVA_HOME" ]; then JDK=$JAVA_HOME; else JDK=$(ls -d $HOME/tools/jdk-17* | head -1); fi
OUT=$APP/out
rm -rf $OUT; mkdir -p $OUT/classes $OUT/dex $OUT/gen $OUT/res
$BT/aapt2 compile --dir $APP/res -o $OUT/res.zip
$BT/aapt2 link -o $OUT/base.apk -I $PLAT --manifest $APP/AndroidManifest.xml \
  -A $APP/assets --min-sdk-version 26 --target-sdk-version 36 \
  --version-code 11 --version-name 2.1 -0 pdf --auto-add-overlay \
  --java $OUT/gen $OUT/res.zip
$JDK/bin/javac -encoding UTF-8 -source 8 -target 8 -bootclasspath $PLAT -nowarn \
  -d $OUT/classes $(find $APP/src -name '*.java') $(find $OUT/gen -name '*.java') > $OUT/javac.log 2>&1 || { grep -v "bootstrap class path" $OUT/javac.log; echo BUILD_FAILED; exit 1; }
$BT/d8 --lib $PLAT --min-api 26 --output $OUT/dex $(find $OUT/classes -name '*.class')
cd $OUT/dex && python3 -c "
import zipfile,shutil
shutil.copy('$OUT/base.apk','$OUT/withdex.apk')
z=zipfile.ZipFile('$OUT/withdex.apk','a',zipfile.ZIP_DEFLATED); z.write('classes.dex','classes.dex'); z.close()"
$BT/zipalign -f -p 4 $OUT/withdex.apk $OUT/aligned.apk
if [ ! -f $APP/debug.keystore ]; then
  $JDK/bin/keytool -genkeypair -keystore $APP/debug.keystore -storepass android -keypass android \
    -alias androiddebugkey -dname "CN=Android Debug,O=Android,C=US" -keyalg RSA -keysize 2048 -validity 10000 >/dev/null 2>&1
fi
$BT/apksigner sign --ks $APP/debug.keystore --ks-pass pass:android --key-pass pass:android \
  --v1-signing-enabled true --v2-signing-enabled true --out $APP/waqfat-reader.apk $OUT/aligned.apk
ls -la $APP/waqfat-reader.apk
unzip -v $APP/waqfat-reader.apk | grep -E "book.pdf|cover.jpg|classes.dex"
