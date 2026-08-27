import os
import subprocess
import base64
from PIL import Image, ImageDraw

def generate_icons(docs_assets_dir, crisis_dir, art_dir):
    res_drawable = "/Users/dmitroparhomenko/AndroidStudioProjects/CyberCraft/CrisisDoctrine/app/src/main/res/drawable-nodpi"
    advisor_path = f"{res_drawable}/px_advisor.png"
    advisor_img = Image.open(advisor_path).convert("RGBA")
    
    size = 512
    radius = 112
    
    # 1. Base Full Canvas (Square) - Clean Dark Military Background
    canvas = Image.new("RGBA", (size, size), (20, 24, 21, 255))
    
    # Scale px_advisor cleanly (Nearest Neighbor) to 360x360
    char_size = 360
    scaled_advisor = advisor_img.resize((char_size, char_size), Image.Resampling.NEAREST)
    
    px = (size - char_size) // 2
    py = (size - char_size) // 2 + 10
    
    # Soft drop shadow for the pixel art
    canvas.paste((0, 0, 0, 160), (px, py + 12), mask=scaled_advisor.split()[3])
    # Paste advisor directly
    canvas.paste(scaled_advisor, (px, py), mask=scaled_advisor)
    
    # Save Play Store Flat Square 512x512
    playstore_icon = canvas.copy()
    play_draw = ImageDraw.Draw(playstore_icon)
    play_draw.rectangle([0, 0, size - 1, size - 1], outline=(58, 74, 55, 255), width=3)
    
    # 2. Rounded Squircle for Web / Docs
    mask = Image.new("L", (size, size), 0)
    mask_draw = ImageDraw.Draw(mask)
    mask_draw.rounded_rectangle([0, 0, size, size], radius=radius, fill=255)
    
    squircle_icon = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    squircle_icon.paste(canvas, (0, 0), mask=mask)
    
    sq_draw = ImageDraw.Draw(squircle_icon)
    sq_draw.rounded_rectangle([1, 1, size - 2, size - 2], radius=radius, outline=(70, 90, 66, 255), width=4)
    sq_draw.rounded_rectangle([5, 5, size - 6, size - 6], radius=radius - 4, outline=(196, 164, 90, 100), width=1)

    for target_dir in [docs_assets_dir, crisis_dir, art_dir]:
        os.makedirs(target_dir, exist_ok=True)
        squircle_icon.save(os.path.join(target_dir, "crisisdoctrine.png"), "PNG")
        squircle_icon.save(os.path.join(target_dir, "crisisdoctrine.webp"), "WEBP", quality=95)
        squircle_icon.save(os.path.join(target_dir, "crisisdoctrine_512.png"), "PNG")
        playstore_icon.save(os.path.join(target_dir, "playstore-icon-512.png"), "PNG")
        squircle_icon.save(os.path.join(target_dir, "icon-squircle-512.png"), "PNG")

    print("Generated 512x512 Icons with ONLY px_advisor.")

def generate_minimalist_feature_graphic_svg(svg_path, is_uk=False):
    res_drawable = "/Users/dmitroparhomenko/AndroidStudioProjects/CyberCraft/CrisisDoctrine/app/src/main/res/drawable-nodpi"
    
    def b64(img_path):
        with open(img_path, "rb") as f:
            return "data:image/png;base64," + base64.b64encode(f.read()).decode("utf-8")

    advisor_b64 = b64(f"{res_drawable}/px_advisor.png")

    badge_text = "ПОКРОКОВА ВІЙСЬКОВО-ПОЛІТИЧНА СТРАТЕГІЯ" if is_uk else "TURN-BASED POLITICAL STRATEGY"
    tagline1 = "Керуй державою під час кризи." if is_uk else "Advise a state in profound crisis."
    tagline2 = "Кожен наказ має ціну. Кожне рішення формує історію." if is_uk else "Every order has a cost. Every decree shapes history."

    pills = [
        ("#C4A45A", "6 Регіонів" if is_uk else "6 Regions"),
        ("#7FA86B", "Повстанці &amp; Розвідка" if is_uk else "Insurgents &amp; Intel"),
        ("#7C9ACC", "100% Офлайн" if is_uk else "100% Offline"),
        ("#C2564F", "Без реклами" if is_uk else "Zero Ads")
    ]

    status_badge_title = "Головний Радник" if is_uk else "Chief Advisor"
    status_badge_sub = "Штаб Республіки" if is_uk else "Republic Command"

    svg = f"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 500" width="1024" height="500">
  <defs>
    <!-- Cinematic Deep Background Gradient -->
    <radialGradient id="bgGlow" cx="40%" cy="50%" r="75%">
      <stop offset="0%" stop-color="#1A201B"/>
      <stop offset="50%" stop-color="#111512"/>
      <stop offset="100%" stop-color="#080A08"/>
    </radialGradient>
    
    <!-- Atmospheric Halos -->
    <radialGradient id="greenAtmosphere" cx="50%" cy="50%" r="50%">
      <stop offset="0%" stop-color="#4E6B4A" stop-opacity="0.32"/>
      <stop offset="100%" stop-color="#4E6B4A" stop-opacity="0"/>
    </radialGradient>
    <radialGradient id="goldAtmosphere" cx="50%" cy="50%" r="50%">
      <stop offset="0%" stop-color="#C4A45A" stop-opacity="0.22"/>
      <stop offset="100%" stop-color="#C4A45A" stop-opacity="0"/>
    </radialGradient>

    <!-- Metallic Gold Gradient for Typography -->
    <linearGradient id="goldTitleGrad" x1="0%" y1="0%" x2="0%" y2="100%">
      <stop offset="0%" stop-color="#FFFDF6"/>
      <stop offset="35%" stop-color="#E8D196"/>
      <stop offset="100%" stop-color="#C4A45A"/>
    </linearGradient>

    <!-- Minimalist Card Frame Gradient -->
    <linearGradient id="heroCardGrad" x1="0%" y1="0%" x2="0%" y2="100%">
      <stop offset="0%" stop-color="#242C25"/>
      <stop offset="100%" stop-color="#161A17"/>
    </linearGradient>

    <!-- Soft Drop Shadows -->
    <filter id="heroShadow" x="-30%" y="-30%" width="160%" height="160%">
      <feDropShadow dx="0" dy="24" stdDeviation="28" flood-color="#000000" flood-opacity="0.8"/>
    </filter>
    <filter id="badgeShadow" x="-20%" y="-20%" width="140%" height="140%">
      <feDropShadow dx="0" dy="8" stdDeviation="12" flood-color="#000000" flood-opacity="0.45"/>
    </filter>
  </defs>

  <style>
    .badge-text {{ font-family: 'Helvetica Neue', Arial, sans-serif; font-weight: 800; font-size: 11px; fill: #C4A45A; letter-spacing: 2.2px; text-anchor: middle; }}
    .hero-title {{ font-family: 'Helvetica Neue', Arial, sans-serif; font-weight: 900; font-size: 44px; fill: url(#goldTitleGrad); letter-spacing: 6.5px; }}
    .tagline1 {{ font-family: 'Georgia', serif; font-size: 21px; fill: #C4A45A; }}
    .tagline2 {{ font-family: 'Helvetica Neue', Arial, sans-serif; font-size: 15px; fill: #9AA898; }}
    .pill-label {{ font-family: 'Helvetica Neue', Arial, sans-serif; font-weight: 700; font-size: 13.5px; fill: #E8EFE6; }}
    .advisor-title {{ font-family: 'Georgia', serif; font-weight: bold; font-size: 18px; fill: #E8EFE6; text-anchor: middle; }}
    .advisor-sub {{ font-family: 'Helvetica Neue', Arial, sans-serif; font-weight: 600; font-size: 12px; fill: #8CA08A; letter-spacing: 1.5px; text-anchor: middle; }}
  </style>

  <!-- Background Layer -->
  <rect width="1024" height="500" fill="url(#bgGlow)" />

  <!-- Ambient Light Effects -->
  <circle cx="240" cy="250" r="320" fill="url(#greenAtmosphere)" />
  <circle cx="760" cy="220" r="340" fill="url(#goldAtmosphere)" />

  <!-- Minimalist Geometric Tactical Rings -->
  <circle cx="240" cy="250" r="210" fill="none" stroke="#4E6B4A" stroke-width="1.2" stroke-opacity="0.25" stroke-dasharray="4,8" />
  <circle cx="240" cy="250" r="235" fill="none" stroke="#C4A45A" stroke-width="1" stroke-opacity="0.15" />

  <!-- LEFT: ICONIC HERO CARD (px_advisor) -->
  <g transform="translate(95, 65)" filter="url(#heroShadow)">
    <!-- Sleek Tactical Card Frame -->
    <rect width="290" height="370" rx="24" fill="url(#heroCardGrad)" stroke="#4A5E46" stroke-width="2" stroke-opacity="0.7"/>
    <rect x="8" y="8" width="274" height="354" rx="18" fill="none" stroke="#C4A45A" stroke-width="1" stroke-opacity="0.3"/>

    <!-- Hero px_advisor Pixel Art -->
    <g transform="translate(35, 30)">
      <image href="{advisor_b64}" width="220" height="220" style="image-rendering: pixelated;"/>
    </g>

    <!-- Character Caption Plate -->
    <text x="145" y="295" class="advisor-title">{status_badge_title}</text>
    <text x="145" y="322" class="advisor-sub">{status_badge_sub}</text>
  </g>

  <!-- RIGHT: MINIMALIST BRANDING, TYPOGRAPHY AND FEATURES -->
  <g transform="translate(440, 0)">
    <!-- Category Badge -->
    <g transform="translate(0, 75)" filter="url(#badgeShadow)">
      <rect width="330" height="32" rx="16" fill="#C4A45A" fill-opacity="0.12" stroke="#C4A45A" stroke-width="1.2" stroke-opacity="0.45"/>
      <text x="165" y="20" class="badge-text">{badge_text}</text>
    </g>

    <!-- Main Title -->
    <g transform="translate(0, 168)">
      <text x="0" y="0" class="hero-title">CRISIS DOCTRINE</text>
    </g>

    <!-- Taglines -->
    <g transform="translate(0, 230)">
      <text x="0" y="0" class="tagline1">{tagline1}</text>
      <text x="0" y="32" class="tagline2">{tagline2}</text>
    </g>

    <!-- 4 Clean Feature Pills in 2x2 Grid -->
    <g transform="translate(0, 320)">
      <!-- Row 1 -->
      <g transform="translate(0, 0)">
        <rect width="240" height="46" rx="23" fill="#1C241E" stroke="#4E6B4A" stroke-opacity="0.3" stroke-width="1.5"/>
        <circle cx="26" cy="23" r="6" fill="{pills[0][0]}"/>
        <text x="44" y="29" class="pill-label">{pills[0][1]}</text>
      </g>
      <g transform="translate(255, 0)">
        <rect width="250" height="46" rx="23" fill="#1C241E" stroke="#4E6B4A" stroke-opacity="0.3" stroke-width="1.5"/>
        <circle cx="26" cy="23" r="6" fill="{pills[1][0]}"/>
        <text x="44" y="29" class="pill-label">{pills[1][1]}</text>
      </g>

      <!-- Row 2 -->
      <g transform="translate(0, 60)">
        <rect width="240" height="46" rx="23" fill="#1C241E" stroke="#4E6B4A" stroke-opacity="0.3" stroke-width="1.5"/>
        <circle cx="26" cy="23" r="6" fill="{pills[2][0]}"/>
        <text x="44" y="29" class="pill-label">{pills[2][1]}</text>
      </g>
      <g transform="translate(255, 60)">
        <rect width="250" height="46" rx="23" fill="#1C241E" stroke="#4E6B4A" stroke-opacity="0.3" stroke-width="1.5"/>
        <circle cx="26" cy="23" r="6" fill="{pills[3][0]}"/>
        <text x="44" y="29" class="pill-label">{pills[3][1]}</text>
      </g>
    </g>
  </g>
</svg>"""

    with open(svg_path, "w", encoding="utf-8") as f:
        f.write(svg)
    print(f"Generated Minimalist Feature Graphic SVG: {svg_path}")

def rasterize_svg_to_png(svg_path, png_path, width=1024, height=500):
    cmd = ["rsvg-convert", "-w", str(width), "-h", str(height), "-f", "png", "-o", png_path, svg_path]
    subprocess.run(cmd, check=True)
    print(f"Rasterized to PNG: {png_path} ({width}x{height})")

if __name__ == "__main__":
    docs_assets = "/Users/dmitroparhomenko/AndroidStudioProjects/CyberCraft/docs/assets"
    crisis_dir = "/Users/dmitroparhomenko/AndroidStudioProjects/CyberCraft/CrisisDoctrine"
    art_dir = "/Users/dmitroparhomenko/.gemini/antigravity/brain/277ef748-d41a-4638-9ad5-990b539df347"

    # 1. Icons (ONLY px_advisor)
    generate_icons(docs_assets, crisis_dir, art_dir)

    # 2. Minimalist Feature Graphic (English & Ukrainian)
    svg_en = f"{crisis_dir}/feature-graphic-1024x500.svg"
    png_en = f"{crisis_dir}/feature-graphic-1024x500.png"
    generate_minimalist_feature_graphic_svg(svg_en, is_uk=False)
    rasterize_svg_to_png(svg_en, png_en, 1024, 500)

    svg_uk = f"{crisis_dir}/feature-graphic-uk-1024x500.svg"
    png_uk = f"{crisis_dir}/feature-graphic-uk-1024x500.png"
    generate_minimalist_feature_graphic_svg(svg_uk, is_uk=True)
    rasterize_svg_to_png(svg_uk, png_uk, 1024, 500)

    # Copy to docs/assets and artifacts
    for src, dst in [
        (svg_en, f"{docs_assets}/crisisdoctrine-feature-1024x500.svg"),
        (png_en, f"{docs_assets}/crisisdoctrine-feature-1024x500.png"),
        (svg_uk, f"{docs_assets}/crisisdoctrine-feature-uk-1024x500.svg"),
        (png_uk, f"{docs_assets}/crisisdoctrine-feature-uk-1024x500.png"),
        (png_en, f"{art_dir}/crisisdoctrine_feature_1024x500.png"),
        (png_uk, f"{art_dir}/crisisdoctrine_feature_uk_1024x500.png"),
    ]:
        with open(src, "rb") as fsrc, open(dst, "wb") as fdst:
            fdst.write(fsrc.read())
