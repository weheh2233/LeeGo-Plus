import CircularProgress from "@/components/ui/CircularProgress";

// 
<div className="md:w-1/2 flex flex-col items-center justify-center">
  <div className="text-5xl font-bold">
    <CircularProgress 
      value={47} 
      size={200} 
      strokeWidth={16} 
      label="理购值" 
      className="text-3xl"
      animateFill={true}
    />
  </div>
  <h2 className="text-6xl font-bold mt-4">47</h2>
  <p className="text-4xl">理购值</p>
</div>