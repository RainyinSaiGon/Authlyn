// Decorative contours. The artwork is static and never reads biometric data.
export function IdentityPrint() {
  return (
    <svg className="identity-print" viewBox="0 0 540 480" fill="none" aria-hidden="true">
      <defs>
        <linearGradient id="ink" x1="0" x2="0.9" y1="0" y2="1">
          <stop stopColor="#6356da" /><stop offset=".4" stopColor="#cbcaff"/>
          <stop offset=".68" stopColor="#9687ff"/><stop offset="1" stopColor="#5149ce"/>
        </linearGradient>
        <linearGradient id="scan"><stop stopColor="#8173ff" stopOpacity="0"/><stop offset=".5" stopColor="#fff"/><stop offset="1" stopColor="#8173ff" stopOpacity="0"/></linearGradient>
        <linearGradient id="beam" x2="0" y2="1"><stop stopColor="#8173ff" stopOpacity="0"/><stop offset="1" stopColor="#8173ff" stopOpacity=".26"/></linearGradient>
      </defs>
      <g stroke="#938aff" strokeWidth="1.5" opacity=".85">
        <path d="M65 93V58h35m340 0h35v35M65 387v35h35m340 0h35v-35"/>
      </g>
      <g transform="rotate(22 270 240)" stroke="url(#ink)" strokeWidth="3.5" strokeLinecap="round">
        {Array.from({length: 19}, (_,i) => {
          const r = 159 - i * 8;
          const y = 203 + i * 2;
          const end = 307 + 100 * Math.sin(i * Math.PI / 23);
          return <path key={i} pathLength="1000"
            strokeDasharray={i%4 === 0 ? '225 19 580 22 190' : '410 18 415 23 175'}
            strokeDashoffset={(i * 117) % 510}
            d={`M${240-r} ${end-34} C${284-r} ${end-79} ${270-r} ${y+43} ${270-r} ${y}
              a${r} ${r*.97} 0 0 1 ${r*2} 0
              C${270+r} ${y+45} ${310+r} ${end-78} ${257+r} ${end+12}`}/>;
        })}
      </g>
      <path d="M65 155h410v100H65z" fill="url(#beam)"/>
      <path d="M16 255h508" stroke="url(#scan)" strokeWidth="2"/>
      <circle cx="382" cy="255" r="12" fill="#ada5ff" opacity=".2"/>
      <circle cx="382" cy="255" r="4" fill="#efeeff"/>
    </svg>
  );
}
