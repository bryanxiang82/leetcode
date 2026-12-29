// 15. 3Sum
// https://leetcode.com/problems/3sum/

import java.util.*;

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        int[] nums = {-1,0,1,2,-1,-4};
        List<List<Integer>> result = s.threeSum(nums);
        System.out.println(result);
    }
    public List<List<Integer>> threeSum(int[] nums) {
        List<List<Integer>> result = new ArrayList<>();
        if(nums == null || nums.length < 3) return result;
        Arrays.sort(nums);
        int n = nums.length;
        for (int i = 0; i < n-2; i++){
            if ( nums[i] > 0) break;
            if(i>0 && nums[i] == nums[i-1]) continue;
            int left = i+1;
            int right = n-1;
            int target = -nums[i];
            while(left < right){
                if(nums[left] + nums[right] == target){
                    result.add(Arrays.asList(nums[i],nums[left],nums[right]));
        
                while(left < right && nums[left] == nums[left+1])left++;
                while(left < right &&nums[right] == nums[right-1])right--;
                left++;
                right--;
                }else if(nums[left] + nums[right] > target){
                    right--;
                }else{
                    left++;
                }        
            }
        }
        return result;
    }
}
