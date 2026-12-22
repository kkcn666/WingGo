<template>
  <svg class="hero-drone" viewBox="0 0 200 180" fill="none" aria-hidden="true">
    <!-- 飞行虚线轨迹 -->
    <path
      d="M6 156 C 42 142 48 96 86 78"
      stroke="#ffffff"
      stroke-width="2"
      stroke-linecap="round"
      stroke-dasharray="2 9"
      opacity=".55"
    />
    <!-- 后侧旋翼 -->
    <ellipse cx="44" cy="50" rx="34" ry="8" fill="#ffffff" opacity=".92" />
    <ellipse cx="152" cy="46" rx="34" ry="8" fill="#ffffff" opacity=".92" />
    <!-- 机臂 -->
    <g stroke="#ffffff" stroke-width="6" stroke-linecap="round" opacity=".9">
      <path d="M66 66 L53 52" />
      <path d="M128 66 L141 52" />
      <path d="M68 100 L55 122" />
      <path d="M132 100 L148 122" />
    </g>
    <!-- 前侧旋翼 -->
    <ellipse cx="50" cy="126" rx="26" ry="6.5" fill="#ffffff" opacity=".68" />
    <ellipse cx="152" cy="126" rx="26" ry="6.5" fill="#ffffff" opacity=".68" />
    <!-- 机身 -->
    <rect x="69" y="60" width="58" height="47" rx="18" fill="#ffffff" />
    <rect x="86" y="70" width="24" height="9" rx="4.5" fill="#0A6F67" opacity=".85" />
    <circle cx="98" cy="93" r="7.5" fill="#0A6F67" />
    <circle cx="98" cy="93" r="3" fill="#BFF1EA" />
    <!-- 挂绳 -->
    <path d="M86 107 v9 M110 107 v9" stroke="#ffffff" stroke-width="4" stroke-linecap="round" />
    <!-- 餐盒 -->
    <rect x="73" y="116" width="50" height="41" rx="11" fill="#FFB27F" />
    <rect x="73" y="116" width="50" height="41" rx="11" fill="url(#parcel-shine)" />
    <defs>
      <linearGradient id="parcel-shine" x1="0" y1="0" x2="1" y2="1">
        <stop offset="0" stop-color="#FFD7B8" />
        <stop offset="1" stop-color="#FF8F52" />
      </linearGradient>
    </defs>
    <path d="M98 116 v41" stroke="#ffffff" stroke-width="5" opacity=".72" />
    <path d="M73 132 h50" stroke="#ffffff" stroke-width="5" opacity=".48" />
    <circle cx="111" cy="141" r="8.5" fill="#ffffff" opacity=".96" />
    <path
      d="M107.3 141.2 l2.7 2.7 4.4-5.2"
      stroke="#EF6422"
      stroke-width="2.1"
      stroke-linecap="round"
      stroke-linejoin="round"
    />
    <!-- 星点 -->
    <circle cx="174" cy="88" r="3" fill="#FFD5B3" />
    <circle cx="24" cy="88" r="2.4" fill="#ffffff" opacity=".7" />
    <path d="M170 112 l2.2 5.4 5.4 2.2 -5.4 2.2 -2.2 5.4 -2.2-5.4 -5.4-2.2 5.4-2.2z" fill="#FFD5B3" opacity=".9" />
  </svg>
</template>

<style scoped>
.hero-drone {
  display: block;
  width: 100%;
  height: auto;
  filter: drop-shadow(0 18px 22px rgba(2, 42, 38, 0.28));
  animation: wg-float 4.5s ease-in-out infinite;
  pointer-events: none;
}
</style>
