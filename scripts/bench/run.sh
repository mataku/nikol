#!/bin/zsh -f
# Run inside the terminal being measured: run.sh <directory with the generated files> <result file>
zmodload zsh/datetime
directory=$1
result=$2
sleep 4
print "size $(stty size)" > $result
for name in ascii japanese sgr; do
  for i in 1 2 3 4 5 6; do
    started=$EPOCHREALTIME
    cat $directory/$name.txt
    printf "%s %d %.3f\n" $name $i $((EPOCHREALTIME - started)) >> $result
    sleep 0.5
  done
done
print "size-after $(stty size)" >> $result
