import { parseSafeAmount } from './financial-input';
describe('Financial numeric JSON boundary',()=>{
  it.each(['16000','50000.1250','0.0001'])('preserves %s',value=>expect(parseSafeAmount(value)).toBe(Number(value)));
  it.each(['0','-1','NaN','Infinity','1e4','0.00001','999999999999999.9999'])('rejects invalid or lossy %s',value=>expect(()=>parseSafeAmount(value)).toThrow());
});
