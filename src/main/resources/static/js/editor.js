// Éditeur riche (Quill) + aperçu Facebook en direct.
// La barre d'outils est volontairement limitée à ce que Facebook sait afficher.
(function () {
    // --- Mention d'une page du carnet : bloc insécable <span class="mention" data-…>Nom</span> -------------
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
            // Coller depuis Word / un site : on ne garde que gras, italique, listes et liens.
            clipboard: { matchVisual: false }
        },
        formats: ['bold', 'italic', 'list', 'link', 'mention']
    });

    // --- « @ » + début du nom : suggestions tirées du carnet de pages ---------------------------------------
    (function mentions() {
        const editor = document.getElementById('editor');
        let book = [];
        fetch(editor.dataset.mentionsUrl, { headers: { Accept: 'application/json' } })
            .then(r => r.ok ? r.json() : [])
            .then(list => { book = list.map(p => ({ ...p, key: fold(p.name) })); })
            .catch(() => {});

        // sans accents ni majuscules : « mairie » trouve « Mairie », « velo » trouve « Vélo »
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
            // « contient » ; les noms qui COMMENCENT par la saisie d'abord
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
                // mousedown (pas click) : l'éditeur ne perd pas la sélection
                li.addEventListener('mousedown', e => { e.preventDefault(); choose(i); });
                return li;
            }));
            const b = quill.getBounds(state.at);
            menu.style.left = Math.max(0, b.left) + 'px';
            menu.style.top = (b.bottom + 4) + 'px'; // getBounds : relatif au conteneur de l'éditeur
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

        // phase de capture sur le conteneur : passe avant le clavier de Quill (Entrée créerait un paragraphe)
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

    // L'aperçu est calculé par le serveur : c'est exactement le texte qui sera publié.
    let timer;
    function refreshPreview() {
        clearTimeout(timer);
        timer = setTimeout(async () => {
            const headers = { 'Content-Type': 'application/x-www-form-urlencoded' };
            if (csrfHeader) headers[csrfHeader] = csrfToken;
            // (pas form.action : les boutons name="action" du formulaire masquent cette propriété)
            const res = await fetch(preview.dataset.url, {
                method: 'POST',
                headers,
                body: new URLSearchParams({ html: html() })
            });
            if (res.ok) {
                const text = await res.text();
                preview.textContent = text;
                counter.textContent = text.length; // même calcul que la vérification côté serveur
            }
        }, 300);
    }

    quill.on('text-change', refreshPreview);
    refreshPreview();

    // --- Images ---------------------------------------------------------------
    // Images existantes : cases « Retirer » / « En premier ». Nouvelles images : gardées dans
    // `pending` et recopiées dans l'<input type=file> (DataTransfer), avec un bouton ✕ chacune.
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

    // Même mise en page que le fragment serveur « mosaic » (layout.html)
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
        input.disabled = false; // un champ désactivé n'est pas envoyé : on réactive pour transmettre les fichiers
    });
})();
