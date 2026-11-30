// Rich-text editor (Quill) + live Facebook preview.
// The toolbar is deliberately limited to what Facebook can display.
(function () {
    // --- Mention of a Page from the directory: atomic block <span class="mention" data-…>Name</span> -------------
    const Embed = Quill.import('blots/embed');
    class MentionBlot extends Embed {
        static blotName = 'mention';
        static tagName = 'SPAN';
        static className = 'mention';

        static create(value) {
            const node = super.create();
            node.dataset.name = value.name;
            if (value.url) node.dataset.url = value.url;
            if (value.pageId) node.dataset.pageId = value.pageId;
            node.textContent = value.name;
            return node;
        }

        static value(node) {
            return {
                name: node.dataset.name || node.textContent.replace(/[﻿​]/g, '').trim(),
                url: node.dataset.url,
                pageId: node.dataset.pageId
            };
        }
    }
    Quill.register(MentionBlot);

    const quill = new Quill('#editor', {
        theme: 'snow',
        placeholder: 'Rédigez votre publication…',
        modules: {
            toolbar: [
                ['bold', 'italic'],
                [{ list: 'bullet' }, { list: 'ordered' }],
                ['link'],
                ['clean']
            ],
            // Pasting from Word / a website: only bold, italic, lists and links are kept.
            clipboard: { matchVisual: false }
        },
        formats: ['bold', 'italic', 'list', 'link', 'mention']
    });

    // --- "@" + start of the name: suggestions from the Page directory ---------------------------------------
    (function mentions() {
        const editor = document.getElementById('editor');
        let book = [];
        fetch(editor.dataset.mentionsUrl, { headers: { Accept: 'application/json' } })
            .then(r => r.ok ? r.json() : [])
            .then(list => { book = list.map(p => ({ ...p, key: fold(p.name) })); })
            .catch(() => {});

        // ignoring accents and case: "mairie" finds "Mairie", "velo" finds "Vélo"
        function fold(s) {
            return s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
        }

        const menu = document.createElement('ul');
        menu.className = 'mention-menu';
        menu.setAttribute('role', 'listbox');
        menu.hidden = true;
        quill.container.append(menu);

        let state = null; // { at, length, items, active }

        function close() {
            menu.hidden = true;
            state = null;
        }

        function search() {
            const sel = quill.getSelection();
            if (!sel || sel.length || !book.length) return close();
            const start = Math.max(0, sel.index - 40);
            const before = quill.getText(start, sel.index - start);
            const m = before.match(/(?:^|[\s(«"'’])@([^@\n]{0,30})$/);
            if (!m) return close();
            const query = fold(m[1]);
            // "contains"; names that START with the input come first
            const items = book.filter(p => p.key.includes(query))
                .sort((a, b) => (b.key.startsWith(query) - a.key.startsWith(query)) || a.key.localeCompare(b.key))
                .slice(0, 8);
            if (!items.length) return close();
            state = { at: sel.index - m[1].length - 1, length: m[1].length + 1, items, active: 0 };
            render();
        }

        function render() {
            menu.replaceChildren(...state.items.map((p, i) => {
                const li = document.createElement('li');
                li.setAttribute('role', 'option');
                li.className = i === state.active ? 'active' : '';
                li.textContent = p.name;
                // mousedown (not click): the editor keeps its selection
                li.addEventListener('mousedown', e => { e.preventDefault(); choose(i); });
                return li;
            }));
            const b = quill.getBounds(state.at);
            menu.style.left = Math.max(0, b.left) + 'px';
            menu.style.top = (b.bottom + 4) + 'px'; // getBounds: relative to the editor's container
            menu.hidden = false;
        }

        function choose(i) {
            const p = state.items[i];
            const at = state.at;
            quill.deleteText(at, state.length, 'user');
            quill.insertEmbed(at, 'mention', { name: p.name, url: p.url, pageId: p.pageId }, 'user');
            quill.insertText(at + 1, ' ', 'user');
            quill.setSelection(at + 2, 0, 'user');
            close();
        }

        quill.on('text-change', (delta, old, source) => { if (source === 'user') search(); });
        quill.on('selection-change', range => { if (!range) close(); });

        // capture phase on the container: runs before Quill's keyboard handling (Enter would create a paragraph)
        quill.container.addEventListener('keydown', e => {
            if (!state || menu.hidden) return;
            const n = state.items.length;
            if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
                state.active = (state.active + (e.key === 'ArrowDown' ? 1 : n - 1)) % n;
                render();
            } else if (e.key === 'Enter' || e.key === 'Tab') {
                choose(state.active);
            } else if (e.key === 'Escape') {
                close();
            } else {
                return;
            }
            e.preventDefault();
            e.stopPropagation();
        }, true);
    })();

    const form = document.getElementById('post-form');
    const hidden = document.getElementById('contentHtml');
    const preview = document.getElementById('fb-preview');
    const counter = document.getElementById('char-count');

    const csrfToken = document.querySelector('meta[name="_csrf"]')?.content;
    const csrfHeader = document.querySelector('meta[name="_csrf_header"]')?.content;

    function html() {
        return quill.getLength() <= 1 ? '' : quill.root.innerHTML;
    }

    // The preview is computed by the server: it is exactly the text that will be published.
    let timer;
    function refreshPreview() {
        clearTimeout(timer);
        timer = setTimeout(async () => {
            const headers = { 'Content-Type': 'application/x-www-form-urlencoded' };
            if (csrfHeader) headers[csrfHeader] = csrfToken;
            // (not form.action: the form's name="action" buttons shadow this property)
            const res = await fetch(preview.dataset.url, {
                method: 'POST',
                headers,
                body: new URLSearchParams({ html: html() })
            });
            if (res.ok) {
                const text = await res.text();
                preview.textContent = text;
                counter.textContent = text.length; // same computation as the server-side check
            }
        }, 300);
    }

    quill.on('text-change', refreshPreview);
    refreshPreview();

    // --- Images ---------------------------------------------------------------
    // Existing images: "Retirer" (remove) / "En premier" (first) checkboxes. New images: kept in
    // `pending` and copied into the <input type=file> (DataTransfer), each with a ✕ button.
    const input = document.getElementById('images');
    const max = parseInt(input.dataset.max, 10) || 10;
    const existingBox = document.getElementById('existing-images');
    const newBox = document.getElementById('new-images');
    const countHint = document.getElementById('images-count');
    const mosaic = document.getElementById('fb-images');
    let pending = [];

    function existing() {
        if (!existingBox) return [];
        const tiles = [...existingBox.querySelectorAll('.thumb')];
        tiles.forEach(t => t.classList.toggle('removed', t.querySelector('input[type=checkbox]').checked));
        const kept = tiles.filter(t => !t.classList.contains('removed'));
        const cover = kept.find(t => t.querySelector('input[type=radio]').checked);
        if (cover) kept.splice(kept.indexOf(cover), 1), kept.unshift(cover);
        return kept.map(t => t.dataset.src);
    }

    function syncInput() {
        const dt = new DataTransfer();
        pending.forEach(p => dt.items.add(p.file));
        input.files = dt.files;
    }

    function renderNew() {
        newBox.replaceChildren(...pending.map((p, i) => {
            const tile = document.createElement('div');
            tile.className = 'thumb';
            const img = document.createElement('img');
            img.src = p.url;
            img.alt = '';
            const del = document.createElement('button');
            del.type = 'button';
            del.className = 'remove-new';
            del.title = 'Retirer cette image';
            del.textContent = '✕';
            del.addEventListener('click', () => {
                URL.revokeObjectURL(p.url);
                pending.splice(i, 1);
                syncInput();
                refreshImages();
            });
            const name = document.createElement('small');
            name.className = 'muted';
            name.textContent = p.file.name.length > 18 ? p.file.name.slice(0, 16) + '…' : p.file.name;
            tile.append(img, del, name);
            return tile;
        }));
    }

    // Same layout as the server-side "mosaic" fragment (layout.html)
    function renderMosaic(urls) {
        mosaic.replaceChildren();
        mosaic.className = '';
        if (!urls.length) return;
        const n = urls.length;
        mosaic.className = 'fb-mosaic n' + Math.min(n, 5);
        urls.slice(0, 5).forEach((url, i) => {
            const tile = document.createElement('div');
            tile.className = 'tile';
            const img = document.createElement('img');
            img.src = url;
            img.alt = '';
            tile.append(img);
            if (i === 4 && n > 5) {
                const more = document.createElement('span');
                more.className = 'more';
                more.textContent = '+' + (n - 5);
                tile.append(more);
            }
            mosaic.append(tile);
        });
    }

    function refreshImages() {
        renderNew();
        const urls = existing().concat(pending.map(p => p.url));
        renderMosaic(urls);
        countHint.textContent = urls.length ? urls.length + ' / ' + max + ' images' : '';
        input.disabled = urls.length >= max;
    }

    input.addEventListener('change', () => {
        const room = max - existing().length - pending.length;
        const chosen = [...input.files].filter(f => !pending.some(p => p.file === f));
        chosen.slice(0, Math.max(room, 0)).forEach(f => pending.push({ file: f, url: URL.createObjectURL(f) }));
        if (chosen.length > room) {
            alert('Une publication peut contenir au plus ' + max + ' images : '
                + (chosen.length - Math.max(room, 0)) + ' image(s) ignorée(s).');
        }
        syncInput();
        refreshImages();
    });
    existingBox?.addEventListener('change', refreshImages);
    refreshImages();

    form.addEventListener('submit', () => {
        hidden.value = html();
        input.disabled = false; // a disabled field is not submitted: re-enable it to send the files
    });
})();
