Archives for `tests/web/archive-password.test.js` and `tests/web/rarunpack.test.js`. The other archives of those tests are written by `tests/lib/archives.js`.

| File | Password | Made by |
|---|---|---|
| `rar5-psw.rar`, `rar5-psw-blake.rar`, `rar5-hpsw.rar` | `password` | WinRAR; from the tests of [rarfile](https://github.com/markokr/rarfile) 4.5, ISC licence (below) |
| `rar3-comment-psw.rar` (two empty files) | `password` | the same |
| `rar3-seektest.rar` | none; the test takes its packed bytes and encrypts them | the same |
| `rar5-solid.rar` | none, used in the same way | WinRAR; `test_read_format_rar5_multiple_files_solid.rar` from [libarchive](https://github.com/libarchive/libarchive) 3.7, BSD-2-Clause (its text is in `web/licenses.html`) |
| `rar5-window-history.rar`, `rar5-window-shrink.rar`: solid, with another size of the window for each file | none | `test_read_format_rar5_solid_window_history.rar` and `…_shrink.rar` from the tests of libarchive's development version (what made them is not said there; UnRAR opens them), as above |
| `rar5-loop-bug.rar`: damaged on purpose, libarchive never comes to an end with it | none | `test_read_format_rar5_loop_bug.rar` from libarchive, as above |
| `rar5-large.rar` (64 MB, one line of text again and again) | none | RAR 7.22; `Large.rar` from the tests of SharpCompress, MIT licence (below) |
| `rar4-lz-20mb.rar` (a file of 20 MB, five times the window), `rar4-ppmd.rar` | none | RAR 3; `test_read_format_rar_multi_lzss_blocks.rar` and `test_read_format_rar_compress_best.rar` from libarchive, as above |
| `rar4-solid-psw.rar`, `rar4-solid-hpsw.rar` | `password` | RAR 3 or 4; `test_read_format_rar4_solid_encrypted.rar` and `…_filenames.rar` from libarchive, as above |
| `rar5-same-salt.rar`: `b.txt` and `d.txt` are locked with two passwords and one salt | `password` for `b.txt`; the other is not known | RAR 5; `test_read_format_rar5_encrypted.rar` from libarchive, as above |
| `rar4-solid.rar` (LZ), `rar4-solid-ppmd.rar` (PPMd, LZ and filters in turns): the same seven files | none | RAR; `Rar4.mixed.dict64k_solid.rar` and `Rar4.mixed.ppm_solid.rar` from the tests of [SharpCompress](https://github.com/adamhathcock/sharpcompress), MIT licence (below) |
| `rar5-solid-best.rar`: the same seven files in RAR5, with two of its filters | none | RAR; `Rar5.mixed.best_solid.rar` from SharpCompress, as above |
| `rar4-filters.rar`: each of RAR's six filters in LZ and in PPMd, two of them for the same bytes, the copies of PPMd | none | an encoder written for this archive alone, not kept; UnRAR opens it |
| `rar4-long-password.rar` | in the test | `tests/lib/archives.js` with a key derived by rarfile (RAR 3 treats 29 letters and more in its own way); UnRAR opens it |
| `parol.7z` | `password` | 7-Zip, from two files with a line of text |

rarfile: Copyright (c) 2005-2024 Marko Kreen <markokr@gmail.com>

Permission to use, copy, modify, and/or distribute this software for any purpose with or without fee is hereby granted, provided that
the above copyright notice and this permission notice appear in all copies.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES WITH REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF
MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR ANY SPECIAL, DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY
DAMAGES WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION,
ARISING OUT OF OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THIS SOFTWARE.

SharpCompress: The MIT License (MIT)

Copyright (c) 2014  Adam Hathcock

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in
all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
THE SOFTWARE.
