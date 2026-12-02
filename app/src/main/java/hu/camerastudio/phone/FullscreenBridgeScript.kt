package hu.camerastudio.phone

object FullscreenBridgeScript {

    fun buildInjectionJs(autoStartCamera: Boolean, whiteButtons: Boolean): String {
        val buttonCss = if (whiteButtons) {
            """
            button, .btn, [role="button"], select, input[type="button"], input[type="submit"] {
                color: #FFFFFF !important;
                background: rgba(13, 17, 23, 0.76) !important;
                border: 1px solid rgba(255, 255, 255, 0.28) !important;
                border-radius: 10px !important;
                font-weight: 600 !important;
                text-shadow: 0 1px 2px rgba(0,0,0,0.6) !important;
                backdrop-filter: blur(8px) !important;
                -webkit-backdrop-filter: blur(8px) !important;
                min-height: 44px !important;
                padding: 8px 14px !important;
            }
            button svg, .btn svg {
                stroke: #FFFFFF !important;
                color: #FFFFFF !important;
            }
            """
        } else ""

        return """
        (function() {
            if (window.__cameraStudioApkInjected) return;
            window.__cameraStudioApkInjected = true;

            const style = document.createElement('style');
            style.id = 'camera-studio-apk-fullscreen';
            style.textContent = `
                html, body {
                    margin: 0 !important;
                    padding: 0 !important;
                    width: 100vw !important;
                    height: 100dvh !important;
                    overflow: hidden !important;
                    background: #000000 !important;
                    color: #FFFFFF !important;
                }
                video, #localVideo, #previewVideo, #cameraPreview, canvas {
                    position: fixed !important;
                    inset: 0 !important;
                    width: 100vw !important;
                    height: 100dvh !important;
                    max-width: none !important;
                    max-height: none !important;
                    object-fit: cover !important;
                    z-index: 1 !important;
                    background: #000000 !important;
                }
                header, .topbar, .app-header, footer, .log-box, pre, #log {
                    display: none !important;
                }
                main, .container, .controls, .card, .panel, #controls {
                    position: fixed !important;
                    left: 0 !important;
                    right: 0 !important;
                    bottom: 0 !important;
                    z-index: 20 !important;
                    background: linear-gradient(to top, rgba(0,0,0,0.82), rgba(0,0,0,0.28), transparent) !important;
                    border: none !important;
                    box-shadow: none !important;
                    padding: 12px 14px 18px 14px !important;
                    margin: 0 !important;
                    display: flex !important;
                    flex-wrap: wrap !important;
                    gap: 8px !important;
                    justify-content: center !important;
                    align-items: center !important;
                }
                label, span, p, h1, h2, h3 {
                    color: #FFFFFF !important;
                }
                $buttonCss
            `;
            document.head.appendChild(style);

            window.__setCameraStudioHudVisible = function(visible) {
                const panels = document.querySelectorAll('main, .container, .controls, .card, .panel, #controls');
                panels.forEach(el => {
                    el.style.opacity = visible ? '1' : '0';
                    el.style.pointerEvents = visible ? 'auto' : 'none';
                });
            };

            function tryAutoStartCamera() {
                if (!$autoStartCamera) return;
                const candidates = Array.from(document.querySelectorAll('button, [role="button"]'));
                const startBtn = document.getElementById('btnStart')
                    || document.querySelector('[data-action="start"]')
                    || candidates.find(b => /kamera\s*ind|start\s*cam/i.test((b.textContent || '').trim()));
                if (startBtn && !startBtn.disabled && !startBtn.dataset.apkStarted) {
                    startBtn.dataset.apkStarted = '1';
                    startBtn.click();
                    if (window.AndroidBridge) {
                        window.AndroidBridge.onCameraStarted();
                    }
                }
            }

            setTimeout(tryAutoStartCamera, 350);
            setTimeout(tryAutoStartCamera, 1200);
        })();
        """.trimIndent()
    }
}
