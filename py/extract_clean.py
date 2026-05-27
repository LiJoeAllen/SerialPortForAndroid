#!/usr/bin/env python3
"""Better extraction: filter out binary garbage, keep only readable content."""
import re

files = [
    'doc/36路锁控板指令文档.doc.txt',
    'doc/净水机主控板与安卓板通信协议 new V2.3.doc.txt',
    'doc/美的开门柜驱动板指令V12 .docx.txt',
    'doc/小冻柜驱动板指令V101.docx.txt',
    'doc/JY-M401指令说明.pdf.txt',
    'doc/M109E型售货机控制卡.pdf.txt',
    'doc/WT24_锁控板文档.doc.txt',
]

for fpath in files:
    with open(fpath, 'r', encoding='utf-8', errors='replace') as f:
        content = f.read()
    
    # Filter to keep only Chinese chars, ASCII printable, and common punctuation
    # Remove lines that are mostly garbage (lots of non-Chinese, non-ASCII)
    lines = content.split('\n')
    clean_lines = []
    for line in lines:
        # Count 'good' chars vs bad
        good = 0
        bad = 0
        for c in line:
            if c.isprintable() and (ord(c) < 128 or 0x4E00 <= ord(c) <= 0x9FFF or 0x3000 <= ord(c) <= 0x303F or 0xFF00 <= ord(c) <= 0xFFEF):
                good += 1
            elif c in '\t':
                good += 1
            else:
                bad += 1
        # Keep line if mostly good chars
        total = good + bad
        if total > 0 and good / total > 0.5 and good > 3:
            clean_lines.append(line)
    
    clean_text = '\n'.join(clean_lines)
    outpath = fpath + '.clean'
    with open(outpath, 'w', encoding='utf-8') as f:
        f.write(clean_text)
    
    print(f"\n{'='*70}")
    print(f"CLEANED: {fpath}")
    print(f"{'='*70}")
    # Show first 1500 chars and last 500 chars
    print(clean_text[:1500])
    if len(clean_text) > 2000:
        print(f"\n... [Total chars: {len(clean_text)}, showing last 500] ...\n")
        print(clean_text[-500:])
