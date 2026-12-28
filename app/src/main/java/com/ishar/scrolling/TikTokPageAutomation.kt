package com.ishar.scrolling

internal object TikTokPageAutomation {
    val KEEP_ACTIVE_VIDEO_UNMUTED = """
        (() => {
            const controllerName = '__xvideotvAudioUnmute';
            if (window[controllerName]) {
                window[controllerName]();
                return true;
            }

            // Selectors are hardcoded (1.0.22: remote config removed,
            // full 1.0.14 throwback). sel() always returns the
            // hardcoded fallback, so every call site below reads the
            // same value it read in 1.0.14.
            const sel = (key, fallback) => fallback;

            // Feature isolation + health (1.0.8, from the review): in
            // 1.0.7 every feature lived in one unguarded flow, so a
            // single JS fault silently killed all of them and nothing
            // anywhere reported it. Now each feature installs inside
            // its own try/catch and records the outcome where the app
            // can read it back.
            const health = window.__xvideotvHealth = {};
            const feature = (name, init) => {
                try { init(); health[name] = 'ok'; }
                catch (error) { health[name] = 'fail'; }
            };
            const onCurrentHooks = [];
            const advancedVideos = new WeakMap();
            let scheduleLiveNotificationSweep = () => {};
            let rearmItemObserver = () => {};
            let skipIfSponsoredFn = (video) => false;

            const visibleArea = (video) => {
                const rect = video.getBoundingClientRect();
                const width = Math.max(0, Math.min(rect.right, window.innerWidth) - Math.max(rect.left, 0));
                const height = Math.max(0, Math.min(rect.bottom, window.innerHeight) - Math.max(rect.top, 0));
                if (width * height <= 0) return 0;
                // getComputedStyle forces a style recalculation, so it only runs
                // for videos that are actually inside the viewport; preloaded
                // off-screen videos (the majority in the feed) skip it.
                const style = window.getComputedStyle(video);
                if (style.display === 'none' || style.visibility === 'hidden' || Number(style.opacity) === 0) {
                    return 0;
                }
                return width * height;
            };

            const unmute = (video) => {
                if (!(video instanceof HTMLVideoElement)) return;
                video.defaultMuted = false;
                video.muted = false;
            };

            // IntersectionObserver reports visibility changes only, which is
            // far cheaper than re-measuring every video on every check. Once
            // a video is known to be off-screen it is skipped with no rect or
            // style work at all; videos the observer has not reported on yet
            // fall back to the measuring path below.
            const intersectingVideos = new Set();
            const visibilityKnown = new WeakSet();
            const visibilityObserver = ('IntersectionObserver' in window)
                ? new IntersectionObserver((entries) => {
                    for (const entry of entries) {
                        visibilityKnown.add(entry.target);
                        if (entry.isIntersecting) intersectingVideos.add(entry.target);
                        else intersectingVideos.delete(entry.target);
                    }
                }, { threshold: 0.1 })
                : null;
            const trackVisibility = (video) => {
                if (visibilityObserver) visibilityObserver.observe(video);
            };
            const isKnownOffscreen = (video) => visibilityObserver !== null &&
                visibilityKnown.has(video) && !intersectingVideos.has(video);

            const descriptionStyleId = '__xvideotvHideVideoDescription';
            const hideVideoDescriptions = () => {
                if (document.getElementById(descriptionStyleId)) return;
                const style = document.createElement('style');
                style.id = descriptionStyleId;
                style.textContent = sel('videoDesc',
                    '[data-e2e="browse-video-desc"], [data-e2e="video-desc"]') +
                    ' { display: none !important; }';
                (document.head || document.documentElement).appendChild(style);
            };

            // TikTok floats "someone is LIVE" cards over the feed
            // (1.0.8 rebuild, from the review). The 1.0.7 sweep only
            // looked at elements whose class names contained "Toast" or
            // "Notification" — TikTok's generated classes carry neither,
            // so it never matched anything. This hunt is structural:
            // find the LIVE badge as a TEXT node (a standalone "LIVE"
            // pill or a short "X is live" phrase), then climb to the
            // floating card around it and hide that card. Badges inside
            // the feed's <main> (a live stream in the feed itself) are
            // never touched.
            feature('live', () => {
                const style = document.createElement('style');
                style.id = '__xvideotvHideLiveNotifications';
                style.textContent =
                    '[data-xvideotv-live-notice="hidden"] { display: none !important; }';
                (document.head || document.documentElement).appendChild(style);
                const livePhrase = /\b(sedang live|is live|live now|mulai live|going live|menayangkan live)\b/i;
                const isLiveText = (text) => {
                    const t = (text || '').trim();
                    if (t.length === 0 || t.length > 90) return false;
                    return /^live$/i.test(t) || livePhrase.test(t);
                };
                const subtreeHasOtherBadge = (root, keep) => {
                    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
                    let node;
                    while ((node = walker.nextNode())) {
                        if (keep.contains(node.parentElement)) continue;
                        if (isLiveText(node.nodeValue)) return true;
                    }
                    return false;
                };
                const isVisibleEl = (el) => {
                    const rect = el.getBoundingClientRect();
                    if (rect.width <= 0 || rect.height <= 0) return false;
                    const style = window.getComputedStyle(el);
                    if (style.display === 'none' || style.visibility === 'hidden') return false;
                    // getComputedStyle returns '' for opacity in some
                    // engines when nothing sets it — that means visible.
                    const opacity = style.opacity;
                    return opacity === '' || opacity === undefined || Number(opacity) !== 0;
                };
                const hideCardForBadge = (badge) => {
                    const main = document.querySelector('main');
                    let card = badge;
                    let node = badge.parentElement;
                    for (let step = 0; step < 6 && node; step++) {
                        if (node === document.body || node === document.documentElement) break;
                        if (main && node.contains(main)) break;
                        if (subtreeHasOtherBadge(node, card)) break;
                        const rect = node.getBoundingClientRect();
                        if (rect.width > window.innerWidth * 0.7 ||
                            rect.height > window.innerHeight * 0.5) break;
                        // Stack boundary: if this parent holds a
                        // sibling subtree that is itself a notification
                        // (avatar + text, or a wide text block), the
                        // parent is the shared toast stack — stop below
                        // it. (1.0.8 stopped at the first branching
                        // ancestor and left the card's shell on screen,
                        // blank; 1.0.9 climbs through the shell.)
                        const siblingIsCard = Array.from(node.children).some((sib) => {
                            if (sib === card) return false;
                            const sibRect = sib.getBoundingClientRect();
                            // (1.0.20) A sibling that renders nothing
                            // (zero rect: hidden, or an empty placeholder)
                            // is not another notification on screen — it
                            // must not stop the climb, or the card's shell
                            // is left behind as a blank box.
                            if (sibRect.width <= 0 || sibRect.height <= 0) return false;
                            const sibText = (sib.textContent || '').trim();
                            const hasImg = sib.tagName === 'IMG' ||
                                sib.querySelector('img') !== null;
                            return (hasImg && sibText.length >= 3) ||
                                (sibText.length >= 3 && sibRect.height >= 20 &&
                                    sibRect.width >= 150);
                        });
                        if (siblingIsCard) break;
                        card = node;
                        node = node.parentElement;
                    }
                    if (main && card.closest('main')) return;
                    card.setAttribute('data-xvideotv-live-notice', 'hidden');
                    card.style.setProperty('display', 'none', 'important');
                    // Collapse empty shells (1.0.20): hiding the card can
                    // leave an outer wrapper with its own background or
                    // padding on screen as a blank box (the field report:
                    // content gone, notification still there). Walk up
                    // while the ancestor holds no other VISIBLE child: a
                    // shared stack with other toasts stays, an empty
                    // shell goes with the card. Same guards as the climb:
                    // never past <main>/body, never an ancestor holding
                    // another LIVE badge, never a huge ancestor.
                    let shell = card.parentElement;
                    for (let step = 0; step < 4 && shell; step++) {
                        if (shell === document.body || shell === document.documentElement) break;
                        if (main && shell.contains(main)) break;
                        if (subtreeHasOtherBadge(shell, card)) break;
                        const shellRect = shell.getBoundingClientRect();
                        if (shellRect.width > window.innerWidth * 0.7 ||
                            shellRect.height > window.innerHeight * 0.5) break;
                        const hasVisibleOther = Array.from(shell.children).some(
                            (sib) => sib !== card && isVisibleEl(sib));
                        if (hasVisibleOther) break;
                        shell.setAttribute('data-xvideotv-live-notice', 'hidden');
                        shell.style.setProperty('display', 'none', 'important');
                        card = shell;
                        shell = shell.parentElement;
                    }
                };
                const sweepLiveNotifications = () => {
                    if (!document.body) return;
                    const walker = document.createTreeWalker(
                        document.body, NodeFilter.SHOW_TEXT, {
                            acceptNode: (node) => isLiveText(node.nodeValue)
                                ? NodeFilter.FILTER_ACCEPT : NodeFilter.FILTER_REJECT,
                        });
                    const badges = [];
                    let node;
                    while ((node = walker.nextNode())) {
                        if (node.parentElement) badges.push(node.parentElement);
                    }
                    for (const badge of badges) {
                        if (badge.closest('main')) continue;
                        if (badge.closest('[data-xvideotv-live-notice="hidden"]')) continue;
                        hideCardForBadge(badge);
                    }
                };
                // At most one full-document scan per second, however
                // many callers ask (every playback event, every outside
                // mutation batch, the backstop timer).
                let sweepScheduled = false;
                let lastSweepAt = 0;
                scheduleLiveNotificationSweep = () => {
                    if (sweepScheduled) return;
                    sweepScheduled = true;
                    const wait = Math.max(0, 1000 - (Date.now() - lastSweepAt));
                    setTimeout(() => {
                        sweepScheduled = false;
                        lastSweepAt = Date.now();
                        try { sweepLiveNotifications(); } catch (error) {}
                    }, wait);
                };
                // Backstop: cards can also arrive through mutations the
                // gated observer call below does not classify.
                setInterval(() => { if (!document.hidden) scheduleLiveNotificationSweep(); }, 5000);
            });

            // Public homepage structure observed on TikTok. Unknown layouts fail closed.
            const layoutStyle = document.createElement('style');
            layoutStyle.id = '__xvideotvFeedLayout';
            const feedMain = 'main#' + sel('feedMainId', 'main-content-homepage_hot');
            layoutStyle.textContent =
                '[data-xvideotv-sidebar="hidden"], ' +
                feedMain + ' [data-e2e="anchoring-progress-bar"] { display: none !important; } ' +
                feedMain + '[data-xvideotv-feed="expanded"] { flex: 1 1 auto !important; width: auto !important; }';
            (document.head || document.documentElement).appendChild(layoutStyle);

            const hasClassSuffix = (element, suffix) => element &&
                Array.from(element.classList).some((token) => token.endsWith(suffix));
            const layoutSelector = '[class*="' + sel('sideNavClass', '--DivSideNav') +
                '"], #' + sel('feedMainId', 'main-content-homepage_hot');
            // (1.0.23) Structural rail finder: the strict class path
            // below only matches the home grid while TikTok's generated
            // class names stay the same, so the rail kept showing. A
            // nav landmark outside <main> holding the logo/Home link is
            // the rail; failing that, the element sitting beside <main>
            // that holds the logo link. The right-side Like/comment
            // rail lives inside <main> and holds no logo link, so it is
            // never touched.
            const findSideNav = () => {
                for (const nav of document.querySelectorAll('nav, aside, [role="navigation"]')) {
                    if (nav.closest('main')) continue;
                    if (nav.querySelector('a[href="/"], a[aria-label="Home"], a[aria-label="Beranda"]')) return nav;
                }
                for (const main of document.querySelectorAll('main')) {
                    let sibling = main.previousElementSibling;
                    while (sibling) {
                        if (sibling.querySelector('a[href="/"]')) return sibling;
                        sibling = sibling.previousElementSibling;
                    }
                }
                return null;
            };
            const updateFeedLayout = () => {
                const sideNavPlaceholder = sel('sideNavPlaceholderClass', '--DivSideNavPlaceholderContainer');
                const sideNavContainer = sel('sideNavContainerClass', '--DivSideNavContainer');
                const baseBody = sel('baseBodyClass', '--BaseBodyContainer');
                const feedMainSel = 'main#' + sel('feedMainId', 'main-content-homepage_hot');
                document.querySelectorAll(
                    '[data-xvideotv-layout], [data-xvideotv-sidebar], [data-xvideotv-feed]'
                ).forEach((element) => {
                    element.removeAttribute('data-xvideotv-layout');
                    element.removeAttribute('data-xvideotv-sidebar');
                    element.removeAttribute('data-xvideotv-feed');
                });
                for (const placeholder of document.querySelectorAll('[class*="' + sideNavPlaceholder + '"]')) {
                    if (!hasClassSuffix(placeholder, sideNavPlaceholder) ||
                        placeholder.children.length !== 1 ||
                        !hasClassSuffix(placeholder.firstElementChild, sideNavContainer)) continue;
                    const parent = placeholder.parentElement;
                    const feed = placeholder.nextElementSibling;
                    if (!hasClassSuffix(parent, baseBody) ||
                        !feed || !feed.matches(feedMainSel)) continue;
                    const parentStyle = getComputedStyle(parent);
                    if (parentStyle.display !== 'flex' || parentStyle.flexDirection !== 'row') continue;
                    parent.setAttribute('data-xvideotv-layout', 'home-flex-row');
                    placeholder.setAttribute('data-xvideotv-sidebar', 'hidden');
                    feed.setAttribute('data-xvideotv-feed', 'expanded');
                }
                // (1.0.23) Structural fallback, same marker attribute as
                // the strict path above (the layout <style> hides it).
                // Runs on every layout pass, so a re-rendered rail is
                // hidden again instead of flashing back in.
                const sideNav = findSideNav();
                if (sideNav) sideNav.setAttribute('data-xvideotv-sidebar', 'hidden');
            };
            // TikTok mutates class/style on many elements every frame, so
            // this filter runs very often: plain string checks only (no
            // classList copies). updateFeedLayout() still validates strictly.
            const stripDashes = (value) => value.replace(/^-+/, '');
            const layoutClassRe = new RegExp('--(' +
                stripDashes(sel('baseBodyClass', '--BaseBodyContainer')) + '|' +
                stripDashes(sel('sideNavPlaceholderClass', '--DivSideNavPlaceholderContainer')) + '|' +
                stripDashes(sel('sideNavContainerClass', '--DivSideNavContainer')) + ')');
            const classNameOf = (element) => {
                const name = element && element.className;
                return typeof name === 'string' ? name : '';
            };
            const isRelevantLayoutAttribute = (element) => element instanceof Element && (
                element === document.documentElement || element === document.body ||
                element.id === sel('feedMainId', 'main-content-homepage_hot') ||
                layoutClassRe.test(classNameOf(element)) ||
                element.hasAttribute('data-xvideotv-layout') ||
                element.hasAttribute('data-xvideotv-sidebar') ||
                element.hasAttribute('data-xvideotv-feed') ||
                classNameOf(element.parentElement).includes(sel('sideNavPlaceholderClass', '--DivSideNavPlaceholderContainer'))
            );
            // Revalidate only layout insertions/removals and relevant class/style mutations.
            // Marker attributes are excluded, so this never reacts to its own writes.
            const nodeAffectsLayout = (node) => node instanceof Element &&
                node.tagName !== 'VIDEO' &&
                (node.matches(layoutSelector) ||
                    (node.childElementCount > 0 && node.querySelector(layoutSelector) !== null) ||
                    // (1.0.23) A re-rendered sidebar arrives as a nav
                    // node: re-run the layout pass so the structural
                    // hide above catches it too.
                    node.matches('nav, aside, [role="navigation"]') ||
                    (node.childElementCount > 0 && node.querySelector('nav, aside, [role="navigation"]') !== null));
            // Coalesce mutation storms: TikTok mutates class/style constantly
            // (progress bars, animations), and each batch used to run a full
            // updateFeedLayout() synchronously. One re-check per microtask is
            // enough; the layout cannot change visibly faster than a frame.
            let layoutUpdateScheduled = false;
            const scheduleFeedLayoutUpdate = () => {
                if (layoutUpdateScheduled) return;
                layoutUpdateScheduled = true;
                queueMicrotask(() => {
                    layoutUpdateScheduled = false;
                    updateFeedLayout();
                });
            };
            const layoutObserver = new MutationObserver((records) => {
                let outsideMainAdded = false;
                for (let i = 0; i < records.length; i++) {
                    const record = records[i];
                    let changed = (record.type === 'attributes' && isRelevantLayoutAttribute(record.target)) ||
                        classNameOf(record.target).includes('--BaseBodyContainer');
                    for (let j = 0; j < record.addedNodes.length; j++) {
                        const added = record.addedNodes[j];
                        if (!changed) changed = nodeAffectsLayout(added);
                        // The LIVE sweep only runs when something was
                        // actually added outside the feed (1.0.8, review
                        // I4: it used to run a document scan on EVERY
                        // mutation batch, taxing the first load).
                        if (!outsideMainAdded && added instanceof Element &&
                            !added.closest('main') && !added.closest('head') &&
                            !(added.id || '').startsWith('__xvideotv')) {
                            outsideMainAdded = true;
                        }
                    }
                    for (let j = 0; !changed && j < record.removedNodes.length; j++) {
                        changed = nodeAffectsLayout(record.removedNodes[j]);
                    }
                    if (changed) scheduleFeedLayoutUpdate();
                }
                if (outsideMainAdded) scheduleLiveNotificationSweep();
            });
            // This observer must never sleep: TikTok re-renders its sidebar
            // at unpredictable moments, and a sleeping observer let it stay
            // visible (the 1.0.5 regression, item F, reverted in 1.0.6). It
            // watches for the whole page lifetime, exactly as in 1.0.4.
            feature('layout', () => {
                updateFeedLayout();
                layoutObserver.observe(document.documentElement, {
                    childList: true,
                    subtree: true,
                    attributes: true,
                    attributeFilter: ['class', 'style', 'id'],
                });
                window.addEventListener('resize', scheduleFeedLayoutUpdate);
            });

            let observedVideoContainer = null;
            const observer = new MutationObserver((records) => {
                const videoWasAdded = records.some((record) =>
                    Array.from(record.addedNodes).some((node) =>
                        node instanceof HTMLVideoElement ||
                        (node instanceof Element && node.querySelector('video') !== null)
                    )
                );
                if (videoWasAdded) unmuteCurrentVideo();
            });

            const observeVideoContainer = (video) => {
                rearmItemObserver(video);
                const container = video && video.parentElement;
                if (!container || container === observedVideoContainer) return;
                observer.disconnect();
                observedVideoContainer = container;
                observer.observe(container, { childList: true });
            };

            const currentVideo = () => {
                let firstVideo = null;
                let largestVisibleVideo = null;
                let largestVisibleArea = 0;
                let largestPlayingVideo = null;
                let largestPlayingArea = 0;

                for (const video of document.querySelectorAll('video')) {
                    if (firstVideo === null) firstVideo = video;
                    trackVisibility(video);
                    if (isKnownOffscreen(video)) continue;
                    const area = visibleArea(video);
                    if (area <= 0) continue;

                    if (area > largestVisibleArea) {
                        largestVisibleVideo = video;
                        largestVisibleArea = area;
                    }
                    if (!video.paused && !video.ended && area > largestPlayingArea) {
                        largestPlayingVideo = video;
                        largestPlayingArea = area;
                    }
                }

                return largestPlayingVideo || largestVisibleVideo || firstVideo;
            };

            // The normalizer's poll uses a short-cached accessor so it does
            // not re-measure every video every 500 ms. Playback handlers
            // (here and in the normalizer) use the fresh one: a stale
            // answer right after a scroll would mute or skip the new video.
            window.__xvideotvCurrentVideo = currentVideo;
            let cachedCurrent = null;
            let cachedCurrentAt = 0;
            window.__xvideotvCurrentVideoCached = () => {
                const now = Date.now();
                if (cachedCurrent && cachedCurrent.isConnected && now - cachedCurrentAt < 300) {
                    return cachedCurrent;
                }
                cachedCurrent = currentVideo();
                cachedCurrentAt = now;
                return cachedCurrent;
            };

            // Only the active video may be audible. TikTok keeps neighbouring videos in the
            // DOM and can start them for pre-warming; unmuting those made two streams play
            // at once, which sounds doubled/echoing and distorted.
            const silenceOthers = (active) => {
                for (const video of document.querySelectorAll('video')) {
                    if (video !== active && !video.muted && !video.paused) video.muted = true;
                }
            };
            // Only the video on screen may fetch media data. TikTok preloads
            // its neighbours aggressively; on a TV connection that buffering
            // competes with the page itself and keeps it busy long after it
            // first appears.
            const applyPreloadPolicy = (active) => {
                for (const video of document.querySelectorAll('video')) {
                    const wanted = video === active ? 'auto' : 'none';
                    if (video.preload !== wanted) video.preload = wanted;
                    // The document-start guard spares the marked video.
                    if (video === active) video.setAttribute('data-xvideotv-active', '1');
                    else video.removeAttribute('data-xvideotv-active');
                }
            };
            // The feed item container is found structurally: climb from
            // the video to the ancestor that also holds the action rail
            // (the like/comment anchors). Shared by ad detection, the
            // feed advance, and the minimal-feed mode.
            const railAnchorSelector = sel('railAnchors',
                '[data-e2e="like-icon"], [data-e2e="browse-like-icon"], ' +
                '[data-e2e="comment-icon"], [data-e2e="browse-comment-icon"]');
            const findItemContainer = (video) => {
                if (!(video instanceof HTMLVideoElement)) return null;
                let node = video.parentElement;
                let fallback = null;
                for (let depth = 0; depth < 8 && node; depth++) {
                    if (node.querySelector(railAnchorSelector)) return node;
                    if (!fallback && node.querySelectorAll('video').length <= 2 &&
                        node.querySelector(sel('itemDescOrUsername', '[data-e2e*="desc"], [data-e2e*="username"]'))) {
                        fallback = node;
                    }
                    node = node.parentElement;
                }
                return fallback;
            };
            // Advance the feed one item, the strongest way first: a real
            // ArrowDown keydown dispatched ON the video (it bubbles up
            // through the app's React root, unlike 1.0.7's keydown on
            // document, which nothing below window ever saw), plus the
            // feed scroller scrolled by one screen, verified afterwards.
            const advanceFeed = (fromVideo) => {
                if (fromVideo) {
                    try {
                        fromVideo.dispatchEvent(new KeyboardEvent('keydown', {
                            key: 'ArrowDown', code: 'ArrowDown', keyCode: 40, which: 40,
                            bubbles: true, cancelable: true,
                        }));
                    } catch (error) {}
                }
                const doScroll = () => {
                    let scroller = fromVideo
                        ? (findItemContainer(fromVideo) || fromVideo.parentElement)
                        : null;
                    while (scroller && !(scroller.scrollHeight > scroller.clientHeight + 10)) {
                        scroller = scroller.parentElement;
                    }
                    if (scroller) scroller.scrollBy({ top: window.innerHeight, behavior: 'smooth' });
                    else window.scrollBy({ top: window.innerHeight, behavior: 'smooth' });
                };
                doScroll();
                setTimeout(() => {
                    if (fromVideo && fromVideo.isConnected && currentVideo() === fromVideo) doScroll();
                }, 500);
            };
            // Page-side advance entry point (kept after the 1.0.20
            // native removal): the sponsored skip calls advanceFeed()
            // directly; this wrapper stays for any future app-side
            // caller that needs to advance the feed.
            window.__xvideotvAdvanceFeed = () => {
                const video = currentVideo();
                if (!video) return false;
                advanceFeed(video);
                return true;
            };
            // Sponsored detection (1.0.8 rebuild, from the review). The
            // 1.0.7 rules could never match: the ancestor walk died at
            // the first container holding a second (pre-warm) video, the
            // label test demanded a leaf whose whole text was exactly
            // the ad word, and the container's own attributes were never
            // checked. Now: judge the item container, check its own
            // data-e2e too, and accept a short label that STARTS with
            // the ad word (an icon child no longer defeats it).
            feature('ads', () => {
                const skippedAds = new WeakMap();
                const judged = new WeakMap();
                // TikTok may recycle one <video> element for several feed
                // items, so ad state is tied to the media source, not the element.
                const srcSig = (video) => video.currentSrc || video.src || '';
                // (1.0.23) Fail-open: a video the feed never moved past is
                // a false positive (or an unadvancing player view), not
                // an ad. It is marked here and never judged or paused
                // again, so a mistake degrades to "the video plays".
                const doNotSkipVideos = new WeakSet();
                const doNotSkipSigs = new Set();
                const isDoNotSkip = (video) => {
                    if (doNotSkipVideos.has(video)) return true;
                    const sig = srcSig(video);
                    return !!sig && doNotSkipSigs.has(sig);
                };
                const markDoNotSkip = (video, sig) => {
                    doNotSkipVideos.add(video);
                    if (sig) doNotSkipSigs.add(sig);
                    skippedAds.delete(video);
                };
                const resumeVideo = (video) => {
                    try {
                        video.muted = false;
                        if (video.paused && !video.ended) {
                            const request = video.play();
                            if (request && typeof request.catch === 'function') request.catch(() => {});
                        }
                    } catch (error) {}
                };
                // (1.0.20) Only comments stay excluded (user text, high
                // false-positive risk). The sponsored label lives in the
                // video info/desc area, so the old desc exclusion blinded
                // the scan — that is why ads played through unskipped.
                const excludedSelector = '[data-e2e*="comment"], [class*="Comment"]';
                // (1.0.20) The label is matched STARTS-WITH + word
                // boundary, not whole text: TikTok renders "Sponsored
                // by …" / "Sponsored ·" too, and the old ^…$ regex only
                // accepted the bare word. The word list is hardcoded
                // (1.0.22: remote config removed). The 40-char cap +
                // word boundary alone do NOT keep captions from matching
                // (1.0.23: a caption can start with an ad word) — the
                // caption itself is excluded from the scan below.
                const AD_WORDS_DEFAULT = 'sponsored|sponsor|bersponsor|disponsori|promoted|dipromosikan|iklan|advertisement|ads|ad';
                let adWord;
                try {
                    adWord = new RegExp('^(' + sel('adWords', AD_WORDS_DEFAULT) + ')\\b', 'i');
                } catch (error) {
                    adWord = /^(sponsored|sponsor|bersponsor|disponsori|promoted|dipromosikan|iklan|advertisement|ads|ad)\b/i;
                }
                const e2eMarksAd = (element) => {
                    const value = ((element.getAttribute && element.getAttribute('data-e2e')) || '')
                        .toLowerCase();
                    if (!value) return false;
                    if (value.includes('sponsored')) return true;
                    const tokens = value.split('-');
                    return tokens.includes('ad') || tokens.includes('ads');
                };
                // (1.0.23) The leaf scan covers only the info/desc area:
                // the rail, menus and other UI never carry a sponsored
                // label, but their text can start with an ad word. The
                // caption itself is excluded too — a caption that starts
                // with an ad word ("Ad-free music", "Iklan lucu banget")
                // is user text, not a label. The label is a separate
                // element next to the caption. The data-e2e check above
                // stays container-wide: that is a strong signal, and it
                // is what still catches a label with no caption at all.
                const descSelector = '[data-e2e="browse-video-desc"], [data-e2e="video-desc"]';
                const hasAdMarker = (container) => {
                    if (e2eMarksAd(container)) return true;
                    for (const element of container.querySelectorAll('[data-e2e]')) {
                        if (e2eMarksAd(element)) return true;
                    }
                    const desc = container.querySelector(descSelector);
                    const info = desc ? desc.parentElement : null;
                    if (!info) return false;
                    let scanned = 0;
                    for (const element of info.querySelectorAll('span, p, a, div, strong, button')) {
                        if (++scanned > 200) break;
                        if (element.childElementCount > 1) continue;
                        if (element.closest(excludedSelector)) continue;
                        if (element.closest(descSelector)) continue;
                        const text = (element.textContent || '').trim();
                        if (text.length > 0 && text.length <= 40 && adWord.test(text)) return true;
                    }
                    return false;
                };
                const isSponsored = (video) => {
                    const sig = srcSig(video);
                    // (1.0.23) Fail-open: never re-judge a video the feed
                    // already failed to move past.
                    if (isDoNotSkip(video)) return false;
                    if (sig && skippedAds.get(video) === sig) return true;
                    skippedAds.delete(video);
                    // Re-scanning the item for a label is expensive and
                    // TikTok mutates it constantly: re-judge every 250 ms
                    // while the item is new (late-mounted labels), then
                    // only every 5 s.
                    const now = Date.now();
                    const rec = judged.get(video);
                    if (rec && rec.sig === sig) {
                        const gap = now - rec.first < 4000 ? 250 : 5000;
                        if (now - rec.last < gap) return false;
                        rec.last = now;
                    } else {
                        judged.set(video, { sig, first: now, last: now });
                    }
                    const container = findItemContainer(video);
                    if (!container || !hasAdMarker(container)) return false;
                    if (sig) skippedAds.set(video, sig);
                    return true;
                };
                // (1.0.23) Fail-open advance: mute first (silence is
                // fine), advance, then VERIFY the feed moved. The old
                // code paused first and never resumed — a misjudged
                // video sat paused forever when the advance failed,
                // which is the "stops after one video" field report.
                // The retry chain is driven by the timer below, not by
                // re-judging: isSponsored's throttle would otherwise
                // swallow the retries. After 3 tries without the feed
                // moving, the video resumes and is never skipped again.
                const attemptAdvance = (video) => {
                    // Already failed open: nothing more to advance.
                    if (isDoNotSkip(video)) return;
                    const sig = srcSig(video);
                    const prior = advancedVideos.get(video);
                    const now = Date.now();
                    const samePrior = prior && prior.sig === sig;
                    const tries = samePrior ? prior.tries : 0;
                    if (tries >= 3) {
                        markDoNotSkip(video, sig);
                        resumeVideo(video);
                        return;
                    }
                    if (samePrior && now - prior.at < 1500) return;
                    advancedVideos.set(video, { sig, tries: tries + 1, at: now });
                    advanceFeed(video);
                    setTimeout(() => {
                        if (!video.isConnected || currentVideo() !== video) return;
                        attemptAdvance(video);
                    }, 1800);
                };
                const skipIfSponsored = (video) => {
                    if (!(video instanceof HTMLVideoElement)) return false;
                    if (isDoNotSkip(video)) return false;
                    if (!isSponsored(video)) return false;
                    video.muted = true;
                    attemptAdvance(video);
                    return true;
                };
                skipIfSponsoredFn = skipIfSponsored;
                // Late-mounted labels (review I2): watch the current
                // item's subtree and re-judge when it changes.
                let itemObserver = null;
                let itemVideo = null;
                let itemTimer = null;
                rearmItemObserver = (video) => {
                    if (!(video instanceof HTMLVideoElement)) return;
                    if (itemVideo === video && itemObserver) return;
                    const container = findItemContainer(video);
                    if (!container) return;
                    if (itemObserver) itemObserver.disconnect();
                    itemVideo = video;
                    itemObserver = new MutationObserver(() => {
                        if (itemTimer) return;
                        itemTimer = setTimeout(() => {
                            itemTimer = null;
                            skipIfSponsored(itemVideo);
                        }, 250);
                    });
                    itemObserver.observe(container, {
                        childList: true, subtree: true, attributes: true,
                        attributeFilter: ['data-e2e'],
                    });
                };
            });
            let hooksLastRun = 0;
            let hooksTimer = null;
            const runCurrentHooksNow = (video) => {
                hooksLastRun = Date.now();
                for (const hook of onCurrentHooks) {
                    try { hook(video); } catch (error) {}
                }
            };
            // Throttled (the hooks scan the whole document): at most one
            // run per 500 ms, with a trailing run so late-rendered
            // buttons are still handled.
            const runCurrentHooks = (video) => {
                if (!video) return;
                const wait = 500 - (Date.now() - hooksLastRun);
                if (wait <= 0) { runCurrentHooksNow(video); return; }
                if (hooksTimer) return;
                hooksTimer = setTimeout(() => {
                    hooksTimer = null;
                    const latest = currentVideo();
                    if (latest) runCurrentHooksNow(latest);
                }, wait);
            };
            const unmuteCurrentVideo = () => {
                hideVideoDescriptions();
                scheduleLiveNotificationSweep();
                const video = currentVideo();
                silenceOthers(video);
                applyPreloadPolicy(video);
                if (!skipIfSponsoredFn(video)) unmute(video);
                observeVideoContainer(video);
                runCurrentHooks(video);
            };
            const onVideoPlayback = (event) => {
                hideVideoDescriptions();
                const target = event.target;
                if (!(target instanceof HTMLVideoElement) || target.ended) return;
                if (target === currentVideo()) {
                    silenceOthers(target);
                    applyPreloadPolicy(target);
                    if (!skipIfSponsoredFn(target)) unmute(target);
                    observeVideoContainer(target);
                    runCurrentHooks(target);
                } else if (!target.muted) {
                    target.muted = true;
                }
            };

            // Minimal feed (his idea, as-is; completed in 1.0.9;
            // player-view aware in 1.0.10): only the video and the
            // like/comment buttons with their counts stay visible;
            // everything else is display:none — never removed, so
            // detection that reads this DOM (ads, Like) keeps working.
            // 1.0.9 required data-e2e icons inside a feed-item
            // container and failed open on TikTok's PC player view
            // (his screenshot: nothing hid at all). 1.0.10 finds the
            // buttons three ways — data-e2e (feed), the SAME
            // aria-label matchers the field-proven Like script uses
            // (EN + ID), and the rail order from his screenshot
            // (counted buttons down the right edge, in order: like,
            // comment, bookmark, share) — and prunes at the player
            // container level, because the author block and the
            // bottom bar live outside the video's item subtree. If
            // the buttons cannot be found at all, a partial pass
            // still hides what is provable: the Follow button and
            // the share/bookmark buttons.
            feature('minimal', () => {
                const style = document.createElement('style');
                style.id = '__xvideotvMinimalFeed';
                style.textContent =
                    '[data-xvideotv-min="hidden"] { display: none !important; }';
                (document.head || document.documentElement).appendChild(style);
                const clickableOf = (icon) =>
                    icon.closest('button, [role="button"], a') || icon;
                const hideEl = (el) => {
                    el.setAttribute('data-xvideotv-min', 'hidden');
                    el.style.setProperty('display', 'none', 'important');
                };
                const unhideEl = (el) => {
                    if (!el.hasAttribute('data-xvideotv-min')) return;
                    el.removeAttribute('data-xvideotv-min');
                    el.style.removeProperty('display');
                };
                // Never hide comment panels, dialogs, login or captcha UI.
                const protectedSelector = '[role="dialog"], [data-e2e*="comment"], ' +
                    '[class*="Comment"], [class*="Modal"], [class*="Login"], ' +
                    '[class*="Captcha"], [id*="captcha" i]';
                const isProtected = (el) => el.matches(protectedSelector) ||
                    el.querySelector(protectedSelector) !== null;
                const isCountText = (el) => el.childElementCount === 0 &&
                    /^\s*[\d.,]+\s*[KMB]?\s*$/i.test(el.textContent || '');
                const countNear = (buttonRoot) => {
                    for (const el of buttonRoot.querySelectorAll('span, strong, div')) {
                        if (isCountText(el)) return el;
                    }
                    const parent = buttonRoot.parentElement;
                    if (!parent) return null;
                    for (const sibling of Array.from(parent.children)) {
                        if (sibling === buttonRoot) continue;
                        if (isCountText(sibling)) return sibling;
                        const inner = Array.from(
                            sibling.querySelectorAll('span, strong, div')).filter(isCountText);
                        if (inner.length === 1) return inner[0];
                    }
                    return null;
                };
                const isShown = (el) => {
                    const rect = el.getBoundingClientRect();
                    const st = window.getComputedStyle(el);
                    const cx = rect.left + rect.width / 2;
                    const cy = rect.top + rect.height / 2;
                    return rect.width > 0 && rect.height > 0 &&
                        cx > 0 && cy > 0 && cx < window.innerWidth &&
                        cy < window.innerHeight && st.display !== 'none' &&
                        st.visibility !== 'hidden' && Number(st.opacity) !== 0;
                };
                // The Like/Comments click script's matchers — proven
                // on the real site since 1.0.4 (hold-Left Like).
                const likeLabel = /^\s*(?:like|suka)\b/i;
                const unlikeLabel = /^\s*(?:unlike|batal(?:kan)? suka)\b/i;
                const commentLabel = /\b(?:comments?|komentar)\b/i;
                const rejectLabel = /\b(?:close|tutup|reply|balas|share|bagikan|post|kirim)\b/i;
                const insideCommentList = (el) => el.closest(
                    '[data-e2e*="comment-item"],[data-e2e*="comment-level"],' +
                    '[class*="CommentItem"],[class*="DivCommentContentContainer"]'
                ) !== null;
                const labelHit = (el, kind) => {
                    const texts = [
                        el.getAttribute('aria-label') || '',
                        el.getAttribute('title') || '',
                        (el.innerText || '').trim().slice(0, 40),
                    ];
                    return texts.some((text) => {
                        if (!text || rejectLabel.test(text)) return false;
                        if (kind === 'like') return likeLabel.test(text) || unlikeLabel.test(text);
                        return commentLabel.test(text);
                    });
                };
                const distToVideo = (video, el) => {
                    const v = video.getBoundingClientRect();
                    const r = el.getBoundingClientRect();
                    return Math.hypot(r.left + r.width / 2 - (v.left + v.width / 2),
                        r.top + r.height / 2 - (v.top + v.height / 2));
                };
                const buttonRootOf = (el, root) => {
                    let buttonRoot = clickableOf(el);
                    const parent = buttonRoot.parentElement;
                    if (parent && parent !== root &&
                        parent.querySelectorAll('button, [role="button"], a').length === 1) {
                        buttonRoot = parent;
                    }
                    return buttonRoot;
                };
                // Three strategies; the first full hit wins.
                const findButtons = (video) => {
                    // (a) data-e2e icons (feed layout)
                    const container = findItemContainer(video);
                    if (container) {
                        const likeIcon = container.querySelector(
                            sel('likeIcons', '[data-e2e="like-icon"], [data-e2e="browse-like-icon"]'));
                        const commentIcon = container.querySelector(
                            sel('commentIcons', '[data-e2e="comment-icon"], [data-e2e="browse-comment-icon"]'));
                        if (likeIcon && commentIcon) {
                            return { like: clickableOf(likeIcon), comment: clickableOf(commentIcon), strategy: 'e2e' };
                        }
                    }
                    // (b) aria-labels, EN + ID (the Like script's way)
                    const byLabel = (kind) => {
                        const found = [];
                        document.querySelectorAll('button, [role="button"], [aria-label]').forEach((el) => {
                            if (labelHit(el, kind) && isShown(el) && !insideCommentList(el)) {
                                found.push(el);
                            }
                        });
                        found.sort((x, y) => distToVideo(video, x) - distToVideo(video, y));
                        return found[0] || null;
                    };
                    const likeB = byLabel('like');
                    const commentB = byLabel('comment');
                    if (likeB && commentB && likeB !== commentB) {
                        return { like: likeB, comment: commentB, strategy: 'labels' };
                    }
                    // (c) rail order: the counted buttons down the
                    // right edge are like, comment, bookmark, share.
                    const counted = [];
                    document.querySelectorAll('button, [role="button"], a').forEach((el) => {
                        if (!isShown(el)) return;
                        const rect = el.getBoundingClientRect();
                        if (rect.left + rect.width / 2 < window.innerWidth * 0.7) return;
                        const wrap = el.parentElement;
                        const hasCount =
                            (wrap && Array.from(wrap.querySelectorAll('span, strong, div')).some(isCountText)) ||
                            countNear(el) !== null;
                        if (hasCount) counted.push(el);
                    });
                    counted.sort((x, y) =>
                        x.getBoundingClientRect().top - y.getBoundingClientRect().top);
                    if (counted.length >= 2 && counted[0] !== counted[1]) {
                        return { like: counted[0], comment: counted[1], strategy: 'rail' };
                    }
                    return { like: null, comment: null, strategy: 'none' };
                };
                const hasOtherVisibleVideo = (node, video) => {
                    for (const other of node.querySelectorAll('video')) {
                        if (other !== video && visibleArea(other) > 0) return true;
                    }
                    return false;
                };
                // The prune root: the first ancestor of the video
                // that holds every keeper (plus at most one shell
                // level above it), never crossing another visible
                // video — the player container on the player view,
                // the item root on the feed.
                const findPlayerRoot = (video, keepers) => {
                    let node = video.parentElement;
                    if (keepers.length === 0) {
                        let root = node;
                        for (let depth = 0; depth < 4 && node && node !== document.body; depth++) {
                            if (hasOtherVisibleVideo(node, video)) break;
                            root = node;
                            node = node.parentElement;
                        }
                        return root || video;
                    }
                    for (let depth = 0; depth < 8 && node && node !== document.body; depth++) {
                        if (hasOtherVisibleVideo(node, video)) break;
                        if (keepers.every((k) => node.contains(k))) {
                            const up = node.parentElement;
                            if (up && up !== document.body &&
                                !hasOtherVisibleVideo(up, video)) return up;
                            return node;
                        }
                        node = node.parentElement;
                    }
                    return findItemContainer(video) || video.parentElement || video;
                };
                const applyToItem = (video) => {
                    const found = findButtons(video);
                    try { console.log('[ScrollingMinimal] strategy=' + found.strategy); } catch (e) {}
                    if (found.like && found.comment) {
                        const root = findPlayerRoot(video, [found.like, found.comment]);
                        const keepRoots = new Set([video]);
                        for (const btn of [found.like, found.comment]) {
                            const buttonRoot = buttonRootOf(btn, root);
                            keepRoots.add(buttonRoot);
                            const count = countNear(buttonRoot);
                            if (count) keepRoots.add(count);
                        }
                        const keep = new Set([root]);
                        for (const keeper of keepRoots) {
                            keep.add(keeper);
                            keeper.querySelectorAll('*').forEach((el) => keep.add(el));
                            let node = keeper.parentElement;
                            while (node && node !== root) {
                                keep.add(node);
                                node = node.parentElement;
                            }
                        }
                        const prune = (node) => {
                            for (const child of Array.from(node.children)) {
                                if (keep.has(child)) {
                                    unhideEl(child);
                                    prune(child);
                                } else if (isProtected(child)) {
                                    unhideEl(child);
                                } else {
                                    hideEl(child);
                                }
                            }
                        };
                        prune(root);
                        return true;
                    }
                    // Partial pass: hide only what is provable
                    // without the keepers — the Follow button and
                    // the share/bookmark buttons.
                    const root = findPlayerRoot(video, []);
                    root.querySelectorAll('button, [role="button"], a').forEach((el) => {
                        const text = (el.textContent || '').trim();
                        const aria = el.getAttribute('aria-label') || '';
                        if (/^(ikuti|follow)$/i.test(text) ||
                            /\b(share|bagikan)\b/i.test(aria) ||
                            /\b(bookmark|favorit\w*|simpan|save)\b/i.test(aria)) {
                            hideEl(buttonRootOf(el, root));
                        }
                    });
                };
                // The page top bar: a <header>, or the top strip that
                // carries the search box and doesn't contain <main>.
                const hideTopBar = () => {
                    const main = document.querySelector('main');
                    const targets = new Set(document.querySelectorAll('header'));
                    for (const input of document.querySelectorAll('input')) {
                        if (!/search|cari/i.test(input.getAttribute('placeholder') || '')) continue;
                        let bar = input.parentElement;
                        let best = null;
                        for (let i = 0; i < 6 && bar; i++) {
                            if (main && bar.contains(main)) break;
                            const rect = bar.getBoundingClientRect();
                            if (rect.top <= 4 && rect.height > 0 &&
                                rect.height < window.innerHeight * 0.25) {
                                best = bar;
                            } else if (best) break;
                            bar = bar.parentElement;
                        }
                        if (best) targets.add(best);
                    }
                    targets.forEach((el) => {
                        if (main && el.closest('main')) return;
                        // Keep the Log in button reachable.
                        if (/\b(log ?in|masuk)\b/i.test(el.textContent || '') ||
                            el.querySelector('[data-e2e*="login"]') !== null) {
                            unhideEl(el);
                            return;
                        }
                        hideEl(el);
                    });
                };
                // A completed pass is not repeated for 1.5 s; a partial
                // pass (buttons not found yet) is retried at once. The
                // top-bar search scans inputs, so it runs every 2 s.
                let lastFull = { video: null, at: 0 };
                let lastTopBar = 0;
                onCurrentHooks.push((video) => {
                    const now = Date.now();
                    if (!(lastFull.video === video && now - lastFull.at < 1500)) {
                        const full = applyToItem(video) === true;
                        lastFull = full ? { video, at: now } : { video: null, at: 0 };
                    }
                    if (now - lastTopBar > 2000) {
                        lastTopBar = now;
                        hideTopBar();
                    }
                });
            });
            feature('playback', () => {
                document.addEventListener('play', onVideoPlayback, true);
                document.addEventListener('playing', onVideoPlayback, true);
                unmuteCurrentVideo();
                window[controllerName] = unmuteCurrentVideo;
            });
            return true;
        })();
    """.trimIndent()

    // Document-start preload guard (1.0.8): registered before the page
    // loads, it tags every inserted video preload='none' immediately —
    // the onPageFinished policy of earlier versions arrived after
    // TikTok had already started fetching its neighbours (review I5).
    // The main automation promotes the active video (marked
    // data-xvideotv-active) back to 'auto'.
    val PRELOAD_GUARD = """
        (() => {
            // The first video of the page is the one being watched: it
            // must keep its normal preload, otherwise it sits at
            // preload='none' until the main automation (installed only in
            // onPageFinished) promotes it, which made the first video
            // slow or blank. Every later video is still tagged 'none'.
            let firstGranted = false;
            const mark = (video) => {
                if (video.tagName !== 'VIDEO' ||
                    video.hasAttribute('data-xvideotv-active')) return;
                if (!firstGranted) {
                    firstGranted = true;
                    video.setAttribute('data-xvideotv-active', '1');
                    return;
                }
                try { video.preload = 'none'; } catch (error) {}
            };
            const scan = (node) => {
                if (!node || node.nodeType !== 1) return;
                if (node.tagName === 'VIDEO') mark(node);
                else if (node.querySelectorAll) node.querySelectorAll('video').forEach(mark);
            };
            new MutationObserver((records) => {
                for (const record of records) record.addedNodes.forEach(scan);
            }).observe(document.documentElement, { childList: true, subtree: true });
            document.querySelectorAll('video').forEach(mark);
        })();
    """.trimIndent()

    // Resumes only the most visible video after the app returns to the foreground,
    val RESUME_ACTIVE_VIDEO = """
        (() => {
            let best = null;
            let bestArea = 0;
            for (const video of document.querySelectorAll('video')) {
                const rect = video.getBoundingClientRect();
                const width = Math.max(0, Math.min(rect.right, window.innerWidth) - Math.max(rect.left, 0));
                const height = Math.max(0, Math.min(rect.bottom, window.innerHeight) - Math.max(rect.top, 0));
                if (width * height > bestArea) {
                    best = video;
                    bestArea = width * height;
                }
            }
            if (best && best.paused && !best.ended) {
                const request = best.play();
                if (request && typeof request.catch === 'function') request.catch(() => {});
            }
        })();
    """.trimIndent()

    // Loudness leveler (1.0.8 rebuild, from the review): the 1.0.7
    // chain applied one static compressor + fixed makeup gain to every
    // video and measured nothing, so it could never close the loudness
    // gap BETWEEN videos. This one measures the playing video's level
    // with an analyser and rides a per-video gain toward one target;
    // the compressor remains only as a peak ceiling. Failures never
    // mark a video handled (review I3), and real key presses resume a
    // suspended context.
    private const val AUDIO_NORMALIZER_TEMPLATE = """
        (() => {
            const controllerName = '__xvideotvAudioNormalizer';
            if (window[controllerName]) {
                window[controllerName].setEnabled(__ENABLED__);
                return true;
            }
            const AudioContextClass = window.AudioContext || window.webkitAudioContext;
            if (!AudioContextClass) return false;

            let enabled = __ENABLED__;
            let context = null;
            const chains = [];
            const handled = new WeakSet();
            const TARGET_RMS = 0.12;
            const MIN_GAIN = 0.5;
            const MAX_GAIN = 3.0;
            const NOISE_FLOOR = 0.004;

            const getContext = () => {
                if (!context) {
                    context = new AudioContextClass({ latencyHint: 'playback' });
                    context.addEventListener('statechange', () => {
                        if (context.state === 'suspended') context.resume().catch(() => {});
                    });
                }
                return context;
            };

            const pruneChains = () => {
                for (let i = chains.length - 1; i >= 0; i--) {
                    const chain = chains[i];
                    if (chain.video.isConnected) continue;
                    try { chain.source.disconnect(); } catch (error) {}
                    try { chain.gain.disconnect(); } catch (error) {}
                    try { chain.limiter.disconnect(); } catch (error) {}
                    try { chain.analyser.disconnect(); } catch (error) {}
                    chains.splice(i, 1);
                }
            };

            const attach = async (video) => {
                if (!(video instanceof HTMLVideoElement) || handled.has(video)) return;
                handled.add(video);
                try {
                    const ctx = getContext();
                    if (ctx.state !== 'running') await ctx.resume();
                    if (ctx.state !== 'running') {
                        handled.delete(video);
                        return;
                    }
                    const source = ctx.createMediaElementSource(video);
                    const gain = ctx.createGain();
                    const analyser = ctx.createAnalyser();
                    analyser.fftSize = 2048;
                    const limiter = ctx.createDynamicsCompressor();
                    limiter.threshold.value = -6;
                    limiter.knee.value = 0;
                    limiter.ratio.value = 12;
                    limiter.attack.value = 0.003;
                    limiter.release.value = 0.25;
                    source.connect(gain);
                    gain.connect(limiter);
                    limiter.connect(ctx.destination);
                    gain.connect(analyser);
                    chains.push({
                        video, source, gain, analyser, limiter,
                        level: 0,
                        buffer: new Uint8Array(analyser.fftSize),
                    });
                    pruneChains();
                } catch (error) {
                    handled.delete(video);
                }
            };

            const currentVideo = () =>
                (typeof window.__xvideotvCurrentVideo === 'function')
                    ? window.__xvideotvCurrentVideo() : null;

            const currentVideoCached = () =>
                (typeof window.__xvideotvCurrentVideoCached === 'function')
                    ? window.__xvideotvCurrentVideoCached() : currentVideo();

            const tick = () => {
                pruneChains();
                if (!enabled || !context || context.state !== 'running') return;
                // Nothing playing through the graph: skip the video lookup.
                if (!chains.some((chain) => !chain.video.paused && !chain.video.ended)) return;
                const current = currentVideoCached();
                for (const chain of chains) {
                    const video = chain.video;
                    if (video.paused || video.ended) continue;
                    if (current && video !== current) continue;
                    chain.analyser.getByteTimeDomainData(chain.buffer);
                    let sum = 0;
                    for (let i = 0; i < chain.buffer.length; i++) {
                        const sample = (chain.buffer[i] - 128) / 128;
                        sum += sample * sample;
                    }
                    const rms = Math.sqrt(sum / chain.buffer.length);
                    if (rms < NOISE_FLOOR) continue;
                    chain.level = chain.level === 0 ? rms : chain.level * 0.7 + rms * 0.3;
                    const desired = Math.min(MAX_GAIN, Math.max(MIN_GAIN, TARGET_RMS / chain.level));
                    chain.gain.gain.setTargetAtTime(desired, context.currentTime, 0.4);
                }
            };
            setInterval(() => { if (!document.hidden) tick(); }, 500);

            const onPlayback = (event) => {
                const video = event.target;
                const current = currentVideo();
                if (current && video !== current) return;
                attach(video);
            };
            document.addEventListener('play', onPlayback, true);
            document.addEventListener('playing', onPlayback, true);
            // A real remote key press is a user gesture: use it to wake
            // a context the autoplay policy kept suspended (review I3).
            document.addEventListener('keydown', () => {
                if (context && context.state === 'suspended') {
                    context.resume().catch(() => {});
                }
            }, true);
            window[controllerName] = {
                setEnabled: (value) => {
                    enabled = !!value;
                    if (!enabled) {
                        for (const chain of chains) {
                            try {
                                chain.gain.gain.setTargetAtTime(
                                    1, context ? context.currentTime : 0, 0.1);
                            } catch (error) {}
                        }
                    }
                },
            };
            return true;
        })();
    """

    fun audioNormalizerScript(enabled: Boolean): String =
        AUDIO_NORMALIZER_TEMPLATE.trimIndent().replace("__ENABLED__", enabled.toString())

    // TikTok's own Auto scroll switch (1.0.9; label matching fixed in
    // 1.0.10): it sits on the player's bottom bar. 1.0.9 searched for
    // the exact English text "Auto scroll" and found nothing on
    // Ishar's TV — his TikTok UI is Indonesian, the label reads
    // "Gulir otomatis" (his screenshot), and the switch is a separate
    // element beside the label. 1.0.10 matches the label as a
    // substring in either language, clicks the SWITCH inside the
    // label's container (role=switch / checkbox / aria-checked),
    // falls back to the label's clickable ancestor, and reads the
    // state back. TikTok itself advances and remembers; there is no
    // home-made engine and no app-side marker.
    val TOGGLE_TIKTOK_AUTO_SCROLL = """
        (() => {
            const labelRe = /gulir\s+otomatis|auto\s*scroll/i;
            const labelEls = [];
            document.querySelectorAll(
                'div, span, label, button, [role="switch"], [aria-label]'
            ).forEach((el) => {
                const text = (el.textContent || '').trim();
                const aria = (el.getAttribute('aria-label') || '').trim();
                if ((text.length > 0 && text.length <= 40 && labelRe.test(text)) ||
                    labelRe.test(aria)) {
                    labelEls.push(el);
                }
            });
            if (labelEls.length === 0) return 'not-found';
            const switchSelector =
                '[role="switch"], input[type="checkbox"], [aria-checked]';
            const readState = (el) => {
                if (!el || !el.getAttribute) return null;
                if (el.tagName === 'INPUT') return el.checked ? 'on' : 'off';
                const checked = el.getAttribute('aria-checked');
                if (checked === 'true') return 'on';
                if (checked === 'false') return 'off';
                return null;
            };
            let target = null;
            for (const el of labelEls) {
                if (el.matches(switchSelector)) { target = el; break; }
                const inner = el.querySelector(switchSelector);
                if (inner) { target = inner; break; }
                let scope = el.parentElement;
                for (let i = 0; i < 3 && scope && !target; i++) {
                    const sw = scope.querySelector(switchSelector);
                    if (sw) target = sw;
                    scope = scope.parentElement;
                }
                if (target) break;
            }
            if (!target) {
                const el = labelEls[0];
                target = el.closest('button, [role="button"], a, label') || el;
            }
            target.click();
            let state = readState(target);
            if (state === null) {
                let scope = labelEls[0];
                for (let i = 0; i < 4 && scope && state === null; i++) {
                    const sw = scope.querySelector
                        ? scope.querySelector(switchSelector) : null;
                    state = readState(sw);
                    scope = scope.parentElement;
                }
            }
            return state === null ? 'clicked' : state;
        })();
    """.trimIndent()

    val LIKE_CURRENT_VIDEO = publicControlClickScript("like")
    val OPEN_COMMENTS = publicControlClickScript("comments")

    private fun publicControlClickScript(action: String): String = """
        (() => {
            const action = '$action';
            // Selectors are hardcoded (1.0.22: remote config removed).
            // sel() always returns the hardcoded fallback.
            const sel = (key, fallback) => fallback;
            const isVisible = (element) => {
                const rect = element.getBoundingClientRect();
                const style = window.getComputedStyle(element);
                const cx = rect.left + rect.width / 2;
                const cy = rect.top + rect.height / 2;
                return rect.width > 0 && rect.height > 0 &&
                    cx > 0 && cy > 0 && cx < window.innerWidth && cy < window.innerHeight &&
                    style.display !== 'none' && style.visibility !== 'hidden' && Number(style.opacity) !== 0;
            };
            // Real TikTok labels carry counts and suffixes ("Like video 33K likes",
            // "Read or add comments. 197 comments"), so match on the leading word, not the full string.
            const likeLabel = /^\s*(?:like|suka)\b/i;
            const unlikeLabel = /^\s*(?:unlike|batal(?:kan)? suka)\b/i;
            const commentLabel = /\b(?:comments?|komentar)\b/i;
            const rejectLabel = /\b(?:close|tutup|reply|balas|share|bagikan|post|kirim)\b/i;
            const selectors = action === 'like'
                ? sel('likeIcons', '[data-e2e="like-icon"],[data-e2e="browse-like-icon"]')
                : sel('commentIcons', '[data-e2e="comment-icon"],[data-e2e="browse-comment-icon"]');
            const clickable = (element) => element.closest('button,[role="button"],a') || element;
            const insideCommentList = (element) => element.closest(
                '[data-e2e*="comment-item"],[data-e2e*="comment-level"],[class*="CommentItem"],[class*="DivCommentContentContainer"]'
            ) !== null;
            const isLiked = (element) => {
                const label = (element.getAttribute('aria-label') || element.getAttribute('title') || '').trim();
                return unlikeLabel.test(label) || element.getAttribute('aria-pressed') === 'true' ||
                    element.querySelector('[aria-pressed="true"]') !== null;
            };
            const matchesLabel = (element) => {
                const texts = [
                    element.getAttribute('aria-label') || '',
                    element.getAttribute('title') || '',
                    (element.innerText || '').trim().slice(0, 40),
                ];
                return texts.some((text) => {
                    if (!text || rejectLabel.test(text)) return false;
                    if (action === 'like') return likeLabel.test(text) || unlikeLabel.test(text);
                    return commentLabel.test(text);
                });
            };

            const found = new Set();
            document.querySelectorAll(selectors).forEach((icon) => found.add(clickable(icon)));
            document.querySelectorAll('button,[role="button"],[aria-label]').forEach((element) => {
                if (matchesLabel(element)) found.add(element);
            });
            const candidates = Array.from(found).filter((element) =>
                isVisible(element) && !element.disabled &&
                (action !== 'like' || !insideCommentList(element))
            );
            if (candidates.length === 0) return 'not-found';

            // Prefer the control closest to the video that is actually on screen, so a
            // partially visible neighbouring video is never liked by mistake.
            let reference = { x: window.innerWidth / 2, y: window.innerHeight / 2 };
            let hasVideo = false;
            let bestArea = 0;
            document.querySelectorAll('video').forEach((video) => {
                const rect = video.getBoundingClientRect();
                const width = Math.max(0, Math.min(rect.right, window.innerWidth) - Math.max(rect.left, 0));
                const height = Math.max(0, Math.min(rect.bottom, window.innerHeight) - Math.max(rect.top, 0));
                if (width * height > bestArea) {
                    bestArea = width * height;
                    hasVideo = true;
                    reference = { x: rect.left + rect.width / 2, y: rect.top + rect.height / 2 };
                }
            });
            const distance = (element) => {
                const rect = element.getBoundingClientRect();
                return Math.hypot(rect.left + rect.width / 2 - reference.x, rect.top + rect.height / 2 - reference.y);
            };
            const pool = (action === 'like' && !hasVideo)
                ? candidates.filter((element) => !isLiked(element))
                : candidates;
            if (pool.length === 0) return 'already-liked';
            const control = pool.reduce((best, element) => distance(element) < distance(best) ? element : best);
            if (action === 'like' && isLiked(control)) return 'already-liked';
            control.click();
            return 'clicked';
        })();
    """.trimIndent()
}
