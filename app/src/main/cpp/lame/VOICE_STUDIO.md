# LAME 3.100 (MP3 encoder), bundled for MP3 export

- Source: https://downloads.sourceforge.net/project/lame/lame/3.100/lame-3.100.tar.gz
  (SHA-256 ddfe36cab873794038ae2c1210557ad34857a4b6bdc515785d1da9e175b1da1e)
- Licence: GNU LGPL 2 or later (see COPYING). Only the encoder library (`libmp3lame`) is included,
  unmodified; `config.h` is our own minimal build configuration. It is built as its own shared library
  (`libmp3lame.so`), so it can be replaced, as the LGPL requires.
