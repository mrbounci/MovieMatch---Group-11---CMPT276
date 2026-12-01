// "Show more" / "Show less" for poster rows: <ul class="poster-row" data-show="8">
// Starts with the first 8 in one scrolling row. "Show more" adds 12 at a time
// (as a grid). "Show less" goes back to the first 8.
// Without JavaScript every poster is simply shown.
(function () {
    const STEP = 12;

    document.querySelectorAll(".poster-row[data-show]").forEach(function (row) {
        const start = parseInt(row.dataset.show, 10);
        const items = Array.from(row.children);
        if (items.length <= start) {
            return;
        }
        let shown = start;

        const buttons = document.createElement("div");
        buttons.className = "row-actions show-more";
        const more = document.createElement("button");
        more.type = "button";
        more.className = "btn btn-secondary";
        const less = document.createElement("button");
        less.type = "button";
        less.className = "btn btn-secondary";
        less.textContent = "Show less";
        buttons.append(more, less);
        row.insertAdjacentElement("afterend", buttons);

        function update() {
            items.forEach(function (item, i) { item.hidden = i >= shown; });
            const left = items.length - shown;
            more.hidden = left <= 0;
            more.textContent = "Show " + Math.min(STEP, left) + " more";
            less.hidden = shown <= start;
            row.classList.toggle("expanded", shown > start);
        }

        more.addEventListener("click", function () {
            shown = Math.min(items.length, shown + STEP);
            update();
        });
        less.addEventListener("click", function () {
            shown = start;
            update();
            row.scrollIntoView({ block: "nearest" });
        });
        update();
    });
})();
