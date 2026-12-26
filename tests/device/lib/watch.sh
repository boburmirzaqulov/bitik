# Runs on the device: starts something and photographs the screen until it stops changing. Used by start-time.js.
#   sh watch.sh SKIP TAKE QUIET KNOWN am start -W ...
# SKIP, TAKE: the bytes of a raw picture that count (without the status bar and its clock). KNOWN: checksums of pictures
# already recognized as the finished screen ("" if none): then a moment of calm is enough; otherwise QUIET seconds are.
# With TAP="X Y" in the environment it also taps there, as soon as the bytes PART="SKIP TAKE" of a picture have the checksum HOMES, and says "tap NS";
# before that those are the bytes that count.
# Prints "start NS", "NS CHECKSUM" for every picture, then what am said. No picture leaves the device or is stored.
skip=$1 take=$2 quiet=$3 known=$4; shift 4
said=/data/local/tmp/bitik-am.txt
last= since=0 tap=${TAP:-}
begin=$(date +%s%N)
echo "start $begin"
"$@" > $said 2>&1 &
while :; do
  t=$(date +%s%N)
  if [ -n "$tap" ]; then from=${PART% *} size=${PART#* }; else from=$skip size=$take; fi
  h=$(screencap 2>/dev/null | tail -c +$from 2>/dev/null | head -c $size | md5sum); h=${h%% *}
  echo "$t $h"
  if [ -n "$tap" ] && [ "$h" = "$HOMES" ]; then echo "tap $(date +%s%N)"; input tap $tap; tap= last=; continue; fi
  s=${t%?????????}                    # whole seconds: the shell of Android counts in 32 bits
  if [ "$h" != "$last" ]; then last=$h since=$s; fi
  case " $known " in *" $h "*) calm=2;; *) calm=$quiet;; esac
  if [ $((s - since)) -ge $calm ] || [ $((s - ${begin%?????????})) -ge 40 ]; then break; fi
done
wait
cat $said
