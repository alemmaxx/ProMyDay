#!/bin/bash
# prayer times: the branch "data" if it is there, otherwise straight from the source
mkdir -p web/solat
if git fetch -q --depth 1 origin data 2>/dev/null; then git archive FETCH_HEAD solat | tar x -C web; else python3 -u tools/solat.py web/solat; fi
ls web/solat | wc -l; test -s web/solat/zon.json && test -s web/solat/SGR01.json
