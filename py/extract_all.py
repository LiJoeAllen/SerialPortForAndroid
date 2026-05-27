#!/usr/bin/env python3
"""Extract text from all document files in doc/ directory."""
import zipfile, xml.etree.ElementTree as ET, olefile, fitz, os, re

def extract_docx_text(path):
    """Extract text from .docx file."""
    texts = []
    with zipfile.ZipFile(path) as z:
        xml_content = z.read('word/document.xml')
        root = ET.fromstring(xml_content)
        ns = {'w': 'http://schemas.openxmlformats.org/wordprocessingml/2006/main'}
        for p in root.iter('{http://schemas.openxmlformats.org/wordprocessingml/2006/main}p'):
            p_texts = []
            for r in p.iter('{http://schemas.openxmlformats.org/wordprocessingml/2006/main}r'):
                for t in r.iter('{http://schemas.openxmlformats.org/wordprocessingml/2006/main}t'):
                    if t.text:
                        p_texts.append(t.text)
                # Also check for tab/break in rPr
            if p_texts:
                texts.append(''.join(p_texts))
    return '\n'.join(texts)

def extract_doc_text_better(path):
    """Extract text from old .doc file - try hex dump approach for Chinese text."""
    import struct
    with open(path, 'rb') as f:
        raw = f.read()
    
    # Try to decode as UTF-16LE (common in Word docs)
    result_parts = []
    i = 0
    current_decoded = []
    
    while i < len(raw) - 1:
        u = struct.unpack_from('<H', raw, i)[0]
        if u == 0:
            if current_decoded:
                result_parts.append(''.join(current_decoded))
                current_decoded = []
        elif 0x20 <= u <= 0x7E or u in (0x0A, 0x0D, 0x09):
            current_decoded.append(chr(u))
        elif 0x4E00 <= u <= 0x9FFF or 0x3000 <= u <= 0x303F or 0xFF00 <= u <= 0xFFEF or 0x2000 <= u <= 0x206F:
            current_decoded.append(chr(u))
        elif current_decoded:
            result_parts.append(''.join(current_decoded))
            current_decoded = []
        i += 2
    
    if current_decoded:
        result_parts.append(''.join(current_decoded))
    
    return '\n'.join(result_parts)

def extract_pdf_text(path):
    """Extract text from PDF file using PyMuPDF."""
    texts = []
    doc = fitz.open(path)
    for page in doc:
        texts.append(page.get_text())
    doc.close()
    return '\n'.join(texts)

# Process each file
files = [
    ('doc/36路锁控板指令文档.doc', '.doc'),
    ('doc/净水机主控板与安卓板通信协议 new V2.3.doc', '.doc'),
    ('doc/美的开门柜驱动板指令V12 .docx', '.docx'),
    ('doc/小冻柜驱动板指令V101.docx', '.docx'),
    ('doc/JY-M401指令说明.pdf', '.pdf'),
    ('doc/M109E型售货机控制卡.pdf', '.pdf'),
    ('doc/WT24_锁控板文档.doc', '.doc'),
]

for filepath, ext in files:
    basename = os.path.basename(filepath)
    outpath = os.path.join('doc', basename + '.txt')
    print(f"\n{'='*80}")
    print(f"EXTRACTING: {basename}")
    print(f"{'='*80}")
    
    try:
        if ext == '.docx':
            text = extract_docx_text(filepath)
        elif ext == '.doc':
            text = extract_doc_text_better(filepath)
            if len(text) < 50:
                # Try olefile approach
                try:
                    ole = olefile.OleFileIO(filepath)
                    if ole.exists('WordDocument'):
                        data = ole.openstream('WordDocument').read()
                        text = data.decode('utf-8', errors='replace')
                    ole.close()
                except:
                    pass
        elif ext == '.pdf':
            text = extract_pdf_text(filepath)
        
        print(text[:2000])
        print(f"\n... [Total chars: {len(text)}] ...")
        
        with open(outpath, 'w', encoding='utf-8') as f:
            f.write(text)
        print(f"Saved to: {outpath}")
    except Exception as e:
        print(f"ERROR: {e}")
